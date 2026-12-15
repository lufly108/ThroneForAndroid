//go:build with_sstp

package sstp

import (
	"context"
	"net"
	"net/netip"
	"sync"
	"time"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/adapter/outbound"
	"github.com/sagernet/sing-box/common/dialer"
	C "github.com/sagernet/sing-box/constant"
	"github.com/sagernet/sing-box/log"
	"github.com/sagernet/sing-box/option"
	E "github.com/sagernet/sing/common/exceptions"
	M "github.com/sagernet/sing/common/metadata"
	N "github.com/sagernet/sing/common/network"
)

// TypeSstp 是配置文件里的出站类型名。
const TypeSstp = "sstp"

// OutboundOptions 是 "type": "sstp" 的字段定义（sing-box JSON 小写下划线风格）。
type OutboundOptions struct {
	Server     string `json:"server"`
	ServerPort uint16 `json:"server_port"`
	Username   string `json:"username"`
	Password   string `json:"password"`
	// ServerName 覆盖 TLS SNI / 证书校验域名，留空用 Server。
	ServerName string `json:"server_name,omitempty"`
	// Insecure 跳过证书校验（VPN Gate 那类自签证书必须开）。
	Insecure bool   `json:"insecure,omitempty"`
	MTU      uint32 `json:"mtu,omitempty"`
	// IdleTimeout 隧道空闲多久后重建，默认 5 分钟。
	IdleTimeout string `json:"idle_timeout,omitempty"`
	option.DialerOptions
}

var (
	_ adapter.Outbound = (*Outbound)(nil)
	_ N.Dialer         = (*Outbound)(nil)
)

// RegisterOutbound 在 boxmain 构建 registry 时调用。
func RegisterOutbound(registry *outbound.Registry) {
	outbound.Register[OutboundOptions](registry, TypeSstp, NewOutbound)
}

type Outbound struct {
	outbound.Adapter
	ctx    context.Context
	logger log.ContextLogger
	opts   OutboundOptions

	dialer N.Dialer

	access sync.Mutex
	stack  *Stack
	idle   time.Duration
}

func NewOutbound(ctx context.Context, router adapter.Router, logger log.ContextLogger, tag string, options OutboundOptions) (adapter.Outbound, error) {
	if options.Server == "" {
		return nil, E.New("sstp: 缺少 server")
	}
	if options.ServerPort == 0 {
		options.ServerPort = 443
	}
	if options.Username == "" {
		// VPN Gate 裸链接导入的存量配置可能没带账号，默认 vpn/vpn + 跳过证书校验。
		options.Username = "vpn"
		if options.Password == "" {
			options.Password = "vpn"
		}
	}
	// SSTP 节点多为自签证书，全部允许不安全连接（跳过证书校验）。
	options.Insecure = true
	if options.MTU == 0 {
		options.MTU = 1400
	}
	idle := 5 * time.Minute
	if options.IdleTimeout != "" {
		parsed, err := time.ParseDuration(options.IdleTimeout)
		if err != nil {
			return nil, E.Cause(err, "sstp: idle_timeout")
		}
		idle = parsed
	}
	// SSTP 隧道只有 IPv4，服务器域名强制只解析 A 记录，
	// 避免拿到 opengw 的占位 AAAA（2001::1）拨号超时。
	options.DialerOptions.DomainStrategy = option.DomainStrategy(C.DomainStrategyIPv4Only)
	outboundDialer, err := dialer.NewWithOptions(dialer.Options{
		Context:        ctx,
		Options:        options.DialerOptions,
		RemoteIsDomain: true,
	})
	if err != nil {
		return nil, err
	}
	return &Outbound{
		Adapter: outbound.NewAdapterWithDialerOptions(TypeSstp, tag,
			[]string{N.NetworkTCP, N.NetworkUDP}, options.DialerOptions),
		ctx:    ctx,
		logger: logger,
		opts:   options,
		dialer: outboundDialer,
		idle:   idle,
	}, nil
}

// Start 不做事：真正拨号推迟到第一次 Dial，避免在 endpoint/outbound manager 持锁时握手。
func (o *Outbound) Start(stage adapter.StartStage) error { return nil }

func (o *Outbound) ensureStack() (*Stack, error) {
	o.access.Lock()
	defer o.access.Unlock()
	if o.stack != nil {
		select {
		case <-o.stack.done:
			o.stack.Close()
			o.stack = nil
		default:
			return o.stack, nil
		}
	}
	conn, err := Handshake(o.ctx, HandshakeOptions{
		Addr:       net.JoinHostPort(o.opts.Server, itoa(o.opts.ServerPort)),
		Host:       o.opts.Server,
		ServerName: o.opts.ServerName,
		Username:   o.opts.Username,
		Password:   o.opts.Password,
		Insecure:   o.opts.Insecure,
		Timeout:    12 * time.Second,
		DialFunc: func(ctx context.Context, addr string) (net.Conn, error) {
			ctx, cancel := context.WithTimeout(ctx, 8*time.Second)
			defer cancel()
			host, portStr, err := net.SplitHostPort(addr)
			if err != nil {
				return nil, err
			}
			port := parsePort(portStr)
			if net.ParseIP(host) == nil {
				if ips, err := o.resolveDoH(ctx, host); err == nil {
					var lastErr error
					for _, ip := range ips {
						conn, err := o.dialer.DialContext(ctx, N.NetworkTCP, M.SocksaddrFrom(ip, port))
						if err == nil {
							return conn, nil
						}
						lastErr = err
					}
					return nil, lastErr
				}
			}
			return o.dialer.DialContext(ctx, N.NetworkTCP, M.ParseSocksaddrHostPort(host, port))
		},
	})
	if err != nil {
		return nil, err
	}
	stack, err := NewStack(conn, o.opts.MTU)
	if err != nil {
		conn.Close()
		return nil, err
	}
	o.logger.Info("sstp[", o.Tag(), "]: 隧道就绪 本端=", conn.LocalIP, " 网关=", conn.PeerIP)
	o.stack = stack
	return stack, nil
}

func (o *Outbound) DialContext(ctx context.Context, network string, destination M.Socksaddr) (net.Conn, error) {
	if network == N.NetworkUDP {
		pc, err := o.ListenPacket(ctx, destination)
		if err != nil {
			return nil, err
		}
		return &packetConnAdapter{PacketConn: pc, remote: destination.UDPAddr()}, nil
	}
	if network != N.NetworkTCP {
		return nil, E.New("sstp: 只支持 tcp/udp，收到 ", network)
	}
	stack, err := o.ensureStack()
	if err != nil {
		return nil, err
	}
	if destination.IsFqdn() {
		// gVisor 栈里没有 DNS，经隧道自己解析域名再拨号。
		ips, err := stack.resolveA(ctx, destination.Fqdn)
		if err != nil {
			return nil, err
		}
		var lastErr error
		for _, ip := range ips {
			conn, err := stack.DialContext(ctx, "tcp", net.JoinHostPort(ip.String(), itoa(destination.Port)))
			if err == nil {
				return conn, nil
			}
			lastErr = err
		}
		return nil, lastErr
	}
	return stack.DialContext(ctx, "tcp", destination.String())
}

func (o *Outbound) ListenPacket(ctx context.Context, destination M.Socksaddr) (net.PacketConn, error) {
	stack, err := o.ensureStack()
	if err != nil {
		return nil, err
	}
	if destination.IsFqdn() {
		ips, err := stack.resolveA(ctx, destination.Fqdn)
		if err != nil {
			return nil, err
		}
		ip4 := ips[0].To4()
		if ip4 == nil {
			return nil, E.New("sstp: 解析结果不是 IPv4")
		}
		destination = M.SocksaddrFrom(netip.AddrFrom4([4]byte(ip4)), destination.Port)
	}
	return stack.ListenPacket(ctx, destination.String())
}

type packetConnAdapter struct {
	net.PacketConn
	remote net.Addr
}

func (c *packetConnAdapter) Read(b []byte) (int, error) {
	n, _, err := c.PacketConn.ReadFrom(b)
	return n, err
}

func (c *packetConnAdapter) Write(b []byte) (int, error) {
	return c.PacketConn.WriteTo(b, c.remote)
}

func (c *packetConnAdapter) RemoteAddr() net.Addr { return c.remote }

func (o *Outbound) Close() error {
	o.access.Lock()
	defer o.access.Unlock()
	if o.stack == nil {
		return nil
	}
	err := o.stack.Close()
	o.stack = nil
	return err
}

func itoa(v uint16) string {
	if v == 0 {
		return "0"
	}
	var b [5]byte
	i := len(b)
	for v > 0 {
		i--
		b[i] = byte('0' + v%10)
		v /= 10
	}
	return string(b[i:])
}

func parsePort(s string) uint16 {
	var n int
	for _, c := range s {
		if c < '0' || c > '9' {
			break
		}
		n = n*10 + int(c-'0')
	}
	return uint16(n)
}
