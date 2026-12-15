//go:build with_sstp

package sstp

import (
	"context"
	"encoding/binary"
	"fmt"
	"io"
	"net"
	"strings"
	"sync"
	"time"
)

// 域名目标解析：gVisor 栈里没有 DNS，路由层也不会替出站解析，
// 所以经隧道用 TCP 向公共 DNS 查 A 记录，带简单缓存。
var dnsCache sync.Map // fqdn -> dnsEntry

type dnsEntry struct {
	ips    []net.IP
	expiry time.Time
}

func (s *Stack) resolveA(ctx context.Context, fqdn string) ([]net.IP, error) {
	if v, ok := dnsCache.Load(fqdn); ok {
		if e := v.(dnsEntry); time.Now().Before(e.expiry) && len(e.ips) > 0 {
			return e.ips, nil
		}
	}
	servers := []string{"1.1.1.1:53", "8.8.8.8:53"}
	if s.Conn != nil {
		for _, d := range s.Conn.DNS {
			if ip4 := d.To4(); ip4 != nil {
				servers = append([]string{net.JoinHostPort(ip4.String(), "53")}, servers...)
			}
		}
	}
	var lastErr error
	for _, server := range servers {
		ips, err := s.queryA(ctx, server, fqdn)
		if err == nil && len(ips) > 0 {
			dnsCache.Store(fqdn, dnsEntry{ips: ips, expiry: time.Now().Add(5 * time.Minute)})
			return ips, nil
		}
		lastErr = err
	}
	return nil, fmt.Errorf("sstp: 解析 %s 失败: %v", fqdn, lastErr)
}

func (s *Stack) queryA(ctx context.Context, server, fqdn string) ([]net.IP, error) {
	dctx, cancel := context.WithTimeout(ctx, 8*time.Second)
	defer cancel()
	conn, err := s.DialContext(dctx, "tcp", server)
	if err != nil {
		return nil, err
	}
	defer conn.Close()
	_ = conn.SetDeadline(time.Now().Add(8 * time.Second))

	// 构造 DNS 查询（A 记录，RD=1）
	var q []byte
	q = append(q, 0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)
	for _, label := range strings.Split(strings.TrimSuffix(fqdn, "."), ".") {
		q = append(q, byte(len(label)))
		q = append(q, label...)
	}
	q = append(q, 0x00, 0x00, 0x01, 0x00, 0x01)
	var lenBuf [2]byte
	binary.BigEndian.PutUint16(lenBuf[:], uint16(len(q)))
	if _, err := conn.Write(append(lenBuf[:], q...)); err != nil {
		return nil, err
	}
	if _, err := io.ReadFull(conn, lenBuf[:]); err != nil {
		return nil, err
	}
	resp := make([]byte, binary.BigEndian.Uint16(lenBuf[:]))
	if _, err := io.ReadFull(conn, resp); err != nil {
		return nil, err
	}
	return parseDNSAnswers(resp)
}

func parseDNSAnswers(resp []byte) ([]net.IP, error) {
	if len(resp) < 12 {
		return nil, fmt.Errorf("dns 响应过短")
	}
	qd := int(binary.BigEndian.Uint16(resp[4:6]))
	an := int(binary.BigEndian.Uint16(resp[6:8]))
	off := 12
	skipName := func() error {
		for {
			if off >= len(resp) {
				return fmt.Errorf("dns 响应截断")
			}
			l := int(resp[off])
			if l == 0 {
				off++
				return nil
			}
			if l&0xC0 == 0xC0 {
				off += 2
				return nil
			}
			off += 1 + l
		}
	}
	for i := 0; i < qd; i++ {
		if err := skipName(); err != nil {
			return nil, err
		}
		off += 4
	}
	var ips []net.IP
	for i := 0; i < an; i++ {
		if err := skipName(); err != nil {
			return nil, err
		}
		if off+10 > len(resp) {
			return nil, fmt.Errorf("dns 响应截断")
		}
		typ := binary.BigEndian.Uint16(resp[off : off+2])
		rdlen := int(binary.BigEndian.Uint16(resp[off+8 : off+10]))
		off += 10
		if off+rdlen > len(resp) {
			return nil, fmt.Errorf("dns 响应截断")
		}
		if typ == 1 && rdlen == 4 {
			ips = append(ips, net.IPv4(resp[off], resp[off+1], resp[off+2], resp[off+3]))
		}
		off += rdlen
	}
	if len(ips) == 0 {
		return nil, fmt.Errorf("dns 无 A 记录")
	}
	return ips, nil
}
