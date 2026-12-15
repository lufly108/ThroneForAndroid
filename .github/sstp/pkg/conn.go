package sstp

import (
	"bufio"
	"context"
	"crypto/tls"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"net"
	"strings"
	"sync"
	"time"
)

const upgradePath = "/sra_{BA195980-CD49-458b-9E23-C84EE0ADCD75}/"

var (
	errAuthFailed = errors.New("sstp: 认证失败")
	errAborted    = errors.New("sstp: 服务端中止连接")
)

// Conn 是已完成 PPP 协商、可收发原始 IP 包的 SSTP 会话
type Conn struct {
	tlsConn *tls.Conn
	br      *bufio.Reader

	LocalIP  net.IP
	PeerIP   net.IP
	DNS      []net.IP
	PeerName string

	writeMu sync.Mutex
	readMu  sync.Mutex
	pending []byte // 上一个数据包未读完的残余

	closed  bool
	closeMu sync.Mutex

	// PPP 收包回调：由 reader 协程投递
	inbound  chan []byte
	errCh    chan error
	stopOnce sync.Once
}

type HandshakeOptions struct {
	Addr       string
	Host       string
	Username   string
	Password   string
	Insecure   bool
	Timeout    time.Duration
	ServerName string
	// DialFunc 自定义 TCP 拨号（sing-box 出站传入带 protect 的 dialer，
	// 否则安卓上 socket 会被 TUN 捕获形成死循环）。
	DialFunc func(ctx context.Context, addr string) (net.Conn, error)
}

// Handshake 完成 TLS 升级 + 隧道协商 + PPP 认证。
// 部分节点会直接断开 TLS（EOF），自动重试：第二次不带 SNI，第三次恢复 SNI。
func Handshake(ctx context.Context, o HandshakeOptions) (*Conn, error) {
	var lastErr error
	for attempt := 0; attempt < 3; attempt++ {
		oo := o
		if attempt == 1 {
			oo.ServerName = "\x00none"
		}
		conn, err := handshakeOnce(ctx, oo)
		if err == nil {
			return conn, nil
		}
		lastErr = err
		select {
		case <-ctx.Done():
			return nil, lastErr
		case <-time.After(time.Duration(attempt+1) * 600 * time.Millisecond):
		}
	}
	return nil, lastErr
}

func handshakeOnce(ctx context.Context, o HandshakeOptions) (*Conn, error) {
	if o.Timeout <= 0 {
		o.Timeout = 20 * time.Second
	}
	var raw net.Conn
	var err error
	if o.DialFunc != nil {
		raw, err = o.DialFunc(ctx, o.Addr)
	} else {
		addr := o.Addr
		if host, port, herr := net.SplitHostPort(o.Addr); herr == nil && net.ParseIP(host) == nil {
			ips, rerr := resolveDirect(ctx, host)
			if rerr != nil {
				return nil, rerr
			}
			addr = net.JoinHostPort(ips[0].String(), port)
		}
		d := &net.Dialer{Timeout: o.Timeout}
		raw, err = d.DialContext(ctx, "tcp", addr)
	}
	if err != nil {
		return nil, fmt.Errorf("sstp: TCP 连接失败: %w", err)
	}

	sni := o.ServerName
	if sni == "" {
		sni = o.Host
	}
	if sni == "\x00none" {
		sni = ""
	}
	tc := tls.Client(raw, &tls.Config{
		ServerName:         sni,
		InsecureSkipVerify: o.Insecure,
		MinVersion:         tls.VersionTLS10,
	})
	_ = tc.SetDeadline(time.Now().Add(o.Timeout))
	if err := tc.HandshakeContext(ctx); err != nil {
		raw.Close()
		return nil, fmt.Errorf("sstp: TLS 握手失败: %w", err)
	}
	_ = tc.SetDeadline(time.Time{})

	req := "SSTP_DUPLEX_POST " + upgradePath + " HTTP/1.1\r\n" +
		"Host: " + o.Host + "\r\n" +
		"SSTPCORRELATIONID: {%08X-0000-0000-0000-000000000000}\r\n" +
		"Content-Length: 18446744073709551615\r\n\r\n"
	if _, err := tc.Write([]byte(req)); err != nil {
		raw.Close()
		return nil, fmt.Errorf("sstp: 发送升级请求失败: %w", err)
	}

	br := bufio.NewReaderSize(tc, 64*1024)
	_ = tc.SetReadDeadline(time.Now().Add(o.Timeout))
	status, err := br.ReadString('\n')
	if err != nil {
		raw.Close()
		return nil, fmt.Errorf("sstp: 读取升级响应失败: %w", err)
	}
	if !strings.Contains(status, " 200") {
		raw.Close()
		return nil, fmt.Errorf("sstp: 升级被拒绝: %s", strings.TrimSpace(status))
	}
	for {
		line, err := br.ReadString('\n')
		if err != nil {
			raw.Close()
			return nil, fmt.Errorf("sstp: 读取响应头失败: %w", err)
		}
		if line == "\r\n" || line == "\n" {
			break
		}
	}
	_ = tc.SetReadDeadline(time.Time{})

	c := &Conn{
		tlsConn: tc,
		br:      br,
		inbound: make(chan []byte, 128),
		errCh:   make(chan error, 1),
	}
	if err := c.callConnect(); err != nil {
		tc.Close()
		return nil, err
	}
	if err := c.negotiate(o); err != nil {
		tc.Close()
		return nil, err
	}
	go c.readLoop()
	return c, nil
}

func (c *Conn) callConnect() error {
	// 封装协议属性：PPP
	if err := c.writePacket(buildControl(msgCallConnectRequest,
		buildAttr(attrEncapsulatedProtocol, []byte{0x00, 0x01}))); err != nil {
		return err
	}
	// 部分服务端（SoftEther/VPN Gate）跳过 ACK 直接推 PPP，需容错
	for i := 0; i < 4; i++ {
		pkt, err := c.readPacket(20 * time.Second)
		if err != nil {
			return fmt.Errorf("sstp: 等待 CALL_CONNECT 响应失败: %w", err)
		}
		if pkt.isControl {
			switch pkt.msgType {
			case msgCallConnectAck:
				return nil
			case msgCallConnectNak:
				return fmt.Errorf("sstp: CALL_CONNECT_NAK: %x", pkt.data)
			case msgCallAbort:
				return errAborted
			}
			continue
		}
		// 数据包：预取到待处理缓冲
		c.pending = pkt.data
		return nil
	}
	return errors.New("sstp: 未收到有效 CALL_CONNECT 响应")
}

func (c *Conn) negotiate(o HandshakeOptions) error {
	s := &negotiator{conn: c, user: o.Username, pass: o.Password}
	if err := s.lcp(); err != nil {
		return err
	}
	if err := s.auth(); err != nil {
		return err
	}
	if err := s.ipcp(); err != nil {
		return err
	}
	c.LocalIP = s.localIP
	c.PeerIP = s.peerIP
	c.DNS = s.dns
	c.PeerName = s.peerName
	return nil
}

func (c *Conn) writePacket(b []byte) error {
	c.writeMu.Lock()
	defer c.writeMu.Unlock()
	_ = c.tlsConn.SetWriteDeadline(time.Now().Add(20 * time.Second))
	_, err := c.tlsConn.Write(b)
	return err
}

func (c *Conn) readPacket(timeout time.Duration) (packet, error) {
	if c.pending != nil {
		b := c.pending
		c.pending = nil
		return parseBody(b), nil
	}
	if timeout > 0 {
		_ = c.tlsConn.SetReadDeadline(time.Now().Add(timeout))
	} else {
		_ = c.tlsConn.SetReadDeadline(time.Time{})
	}
	var hdr [4]byte
	if _, err := io.ReadFull(c.br, hdr[:]); err != nil {
		return packet{}, err
	}
	total, _, err := parseHeader(hdr[:])
	if err != nil {
		return packet{}, err
	}
	body := make([]byte, total-4)
	if _, err := io.ReadFull(c.br, body); err != nil {
		return packet{}, err
	}
	return parseBody(body), nil
}

// sendPPP 发送 PPP 帧（自动加 ff 03）
func (c *Conn) sendPPP(proto uint16, payload []byte) error {
	f := make([]byte, 4+len(payload))
	f[0] = 0xff
	f[1] = 0x03
	binary.BigEndian.PutUint16(f[2:], proto)
	copy(f[4:], payload)
	return c.writePacket(buildData(f))
}

// readLoop 持续把数据包投递给 inbound
func (c *Conn) readLoop() {
	for {
		pkt, err := c.readPacket(0)
		if err != nil {
			c.fail(err)
			return
		}
		if pkt.isControl {
			switch pkt.msgType {
			case msgCallEchoRequest:
				_ = c.writePacket(buildControl(msgCallEchoResponse, nil))
			case msgCallAbort, msgCallDisconnect:
				_ = c.writePacket(buildControl(msgCallDisconnectAck, nil))
				c.fail(errAborted)
				return
			}
			continue
		}
		p, payload, ok := parsePPP(pkt.data)
		if !ok {
			continue
		}
		switch p.proto {
		case protoLCP:
			if p.code == codeEchoReq {
				_ = c.sendPPP(protoLCP, pppCtl(codeEchoRep, p.id, p.payload))
			}
		case protoIPv4, protoIPv6:
			select {
			case c.inbound <- payload:
			default:
				// 缓冲区满时丢弃，避免阻塞读协程
			}
		}
	}
}

func (c *Conn) fail(err error) {
	c.stopOnce.Do(func() {
		select {
		case c.errCh <- err:
		default:
		}
		close(c.inbound)
	})
}

// ReadPacket 读取一个 IP 包（IPv4/IPv6 原始字节）
func (c *Conn) ReadPacket(p []byte) (int, error) {
	select {
	case pkt, ok := <-c.inbound:
		if !ok {
			select {
			case err := <-c.errCh:
				return 0, err
			default:
				return 0, io.EOF
			}
		}
		n := copy(p, pkt)
		if n < len(pkt) {
			return n, io.ErrShortBuffer
		}
		return n, nil
	case <-time.After(60 * time.Second):
		return 0, errors.New("sstp: 读取超时")
	}
}

// WritePacket 写入一个 IP 包
func (c *Conn) WritePacket(p []byte) (int, error) {
	if len(p) < 1 {
		return 0, errors.New("sstp: 空包")
	}
	var proto uint16
	switch p[0] >> 4 {
	case 4:
		proto = protoIPv4
	case 6:
		proto = protoIPv6
	default:
		return 0, errors.New("sstp: 非 IP 包")
	}
	if err := c.sendPPP(proto, p); err != nil {
		return 0, err
	}
	return len(p), nil
}

func (c *Conn) Close() error {
	c.closeMu.Lock()
	if c.closed {
		c.closeMu.Unlock()
		return nil
	}
	c.closed = true
	c.closeMu.Unlock()
	_ = c.writePacket(buildControl(msgCallDisconnect, nil))
	c.stopOnce.Do(func() { close(c.inbound) })
	return c.tlsConn.Close()
}
