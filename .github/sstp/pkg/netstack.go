//go:build with_sstp

package sstp

import (
	"context"
	"fmt"
	"io"
	"net"
	"net/netip"

	"github.com/sagernet/gvisor/pkg/buffer"
	"github.com/sagernet/gvisor/pkg/tcpip"
	"github.com/sagernet/gvisor/pkg/tcpip/adapters/gonet"
	"github.com/sagernet/gvisor/pkg/tcpip/header"
	"github.com/sagernet/gvisor/pkg/tcpip/link/channel"
	"github.com/sagernet/gvisor/pkg/tcpip/network/ipv4"
	"github.com/sagernet/gvisor/pkg/tcpip/stack"
	"github.com/sagernet/gvisor/pkg/tcpip/transport/tcp"
	"github.com/sagernet/gvisor/pkg/tcpip/transport/udp"
)

// Stack 把 SSTP 隧道包装成可 DialContext 的用户态 TCP/IP 栈。
type Stack struct {
	Conn   *Conn
	ep     *channel.Endpoint
	stack  *stack.Stack
	ctx    context.Context
	cancel context.CancelFunc
	done   chan struct{}
}

// NewStack 在已完成 PPP 协商的 Conn 上建栈。mtu<=0 时用 1400。
func NewStack(c *Conn, mtu uint32) (*Stack, error) {
	if mtu == 0 || mtu > 1500 {
		mtu = 1400
	}
	s := &Stack{Conn: c, done: make(chan struct{})}
	s.ctx, s.cancel = context.WithCancel(context.Background())

	ep := channel.New(1024, mtu, "")
	st := stack.New(stack.Options{
		NetworkProtocols:   []stack.NetworkProtocolFactory{ipv4.NewProtocol},
		TransportProtocols: []stack.TransportProtocolFactory{tcp.NewProtocol, udp.NewProtocol},
	})

	local := netip.MustParseAddr(c.LocalIP.String())
	peer := netip.MustParseAddr(c.PeerIP.String())

	const nicID = tcpip.NICID(1)
	if err := st.CreateNIC(nicID, ep); err != nil {
		return nil, fmt.Errorf("CreateNIC: %v", err)
	}
	if err := st.AddProtocolAddress(nicID, tcpip.ProtocolAddress{
		Protocol: header.IPv4ProtocolNumber,
		AddressWithPrefix: tcpip.AddrFrom4(local.As4()).
			WithPrefix(),
	}, stack.AddressProperties{}); err != nil {
		return nil, fmt.Errorf("AddProtocolAddress: %v", err)
	}
	// 默认路由指向网关
	st.SetRouteTable([]tcpip.Route{{
		Destination: header.IPv4EmptySubnet,
		Gateway:     tcpip.AddrFrom4(peer.As4()),
		NIC:         nicID,
	}})
	st.SetPromiscuousMode(nicID, true)

	s.ep, s.stack = ep, st
	go s.linkUp()
	go s.linkDown()
	return s, nil
}

// linkUp: gVisor 发出 IP 包 → 写进隧道
func (s *Stack) linkUp() {
	for {
		pkt := s.ep.ReadContext(s.ctx)
		if pkt == nil {
			return
		}
		b := pkt.ToBuffer()
		raw := b.Flatten()
		_, _ = s.Conn.WritePacket(raw)
		b.Release()
		pkt.DecRef()
	}
}

// linkDown: 隧道收到 IP 包 → 注入 gVisor
func (s *Stack) linkDown() {
	defer close(s.done)
	buf := make([]byte, 2048)
	for {
		n, err := s.Conn.ReadPacket(buf)
		if err != nil {
			return
		}
		if n < 20 || buf[0]>>4 != 4 {
			continue
		}
		pkb := stack.NewPacketBuffer(stack.PacketBufferOptions{
			Payload: buffer.MakeWithData(append([]byte(nil), buf[:n]...)),
		})
		s.ep.InjectInbound(header.IPv4ProtocolNumber, pkb)
		pkb.DecRef()
	}
}

// DialContext 通过隧道建立 TCP 连接，实现 sing-box 的 N.Dialer。
func (s *Stack) DialContext(ctx context.Context, network string, addr string) (net.Conn, error) {
	if network != "tcp" && network != "tcp4" {
		return nil, fmt.Errorf("sstp: 仅支持 tcp，收到 %q", network)
	}
	ap, err := netip.ParseAddrPort(addr)
	if err != nil {
		return nil, err
	}
	full, err := gonet.DialContextTCP(ctx, s.stack, tcpip.FullAddress{
		NIC:  1,
		Addr: tcpip.AddrFrom4(ap.Addr().As4()),
		Port: ap.Port(),
	}, ipv4.ProtocolNumber)
	if err != nil {
		return nil, err
	}
	return &tcpConn{Conn: full}, nil
}

type tcpConn struct{ net.Conn }

// ListenUDP 简化版：单流 UDP 不在此实现（sing-box 走 conn 包装）
func (s *Stack) Close() error {
	s.cancel()
	if s.stack != nil {
		s.stack.Close()
	}
	return s.Conn.Close()
}

var (
	_ io.Closer = (*Stack)(nil)
	_ net.Conn  = (*tcpConn)(nil)
)

// ListenPacket 通过隧道建立 UDP 会话（DNS 等），返回 PacketConn。
func (s *Stack) ListenPacket(ctx context.Context, addr string) (net.PacketConn, error) {
	ap, err := netip.ParseAddrPort(addr)
	if err != nil {
		return nil, err
	}
	remote := &tcpip.FullAddress{
		NIC:  1,
		Addr: tcpip.AddrFrom4(ap.Addr().As4()),
		Port: ap.Port(),
	}
	uc, err := gonet.DialUDP(s.stack, nil, remote, ipv4.ProtocolNumber)
	if err != nil {
		return nil, err
	}
	return &udpPacketConn{UDPConn: uc, remote: net.UDPAddrFromAddrPort(ap)}, nil
}

type udpPacketConn struct {
	*gonet.UDPConn
	remote *net.UDPAddr
}

func (c *udpPacketConn) ReadFrom(p []byte) (int, net.Addr, error) {
	n, err := c.UDPConn.Read(p)
	return n, c.remote, err
}

func (c *udpPacketConn) WriteTo(p []byte, _ net.Addr) (int, error) {
	return c.UDPConn.Write(p)
}
