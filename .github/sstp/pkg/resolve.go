package sstp

import (
	"context"
	"encoding/binary"
	"fmt"
	"io"
	"net"
	"strings"
	"time"
)

// resolveDirect 直接向公共 DNS（IP 地址）查询 A 记录，绕过系统解析器。
// 安卓上 Go 系统解析器在 VPN 运行时会把查询送进隧道形成死循环，
// 导致 SSTP 服务器域名解析失败（no such host / 超时）。
func resolveDirect(ctx context.Context, fqdn string) ([]net.IP, error) {
	if ip := net.ParseIP(fqdn); ip != nil {
		return []net.IP{ip}, nil
	}
	servers := []string{"223.5.5.5:53", "119.29.29.29:53", "1.1.1.1:53", "8.8.8.8:53"}
	var q []byte
	q = append(q, 0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)
	for _, label := range strings.Split(strings.TrimSuffix(fqdn, "."), ".") {
		q = append(q, byte(len(label)))
		q = append(q, label...)
	}
	q = append(q, 0x00, 0x00, 0x01, 0x00, 0x01)

	var lastErr error
	for _, server := range servers {
		dctx, cancel := context.WithTimeout(ctx, 4*time.Second)
		conn, err := (&net.Dialer{}).DialContext(dctx, "udp", server)
		cancel()
		if err != nil {
			lastErr = err
			continue
		}
		_ = conn.SetDeadline(time.Now().Add(4 * time.Second))
		if _, err := conn.Write(q); err != nil {
			lastErr = err
			conn.Close()
			continue
		}
		buf := make([]byte, 2048)
		n, err := conn.Read(buf)
		conn.Close()
		if err != nil {
			lastErr = err
			continue
		}
		ips, err := parseAAnswers(buf[:n])
		if err == nil && len(ips) > 0 {
			return ips, nil
		}
		lastErr = err
	}
	// UDP 不通时试 TCP DNS，最后退回系统解析器
	for _, server := range servers {
		dctx, cancel := context.WithTimeout(ctx, 4*time.Second)
		conn, err := (&net.Dialer{}).DialContext(dctx, "tcp", server)
		cancel()
		if err != nil {
			lastErr = err
			continue
		}
		_ = conn.SetDeadline(time.Now().Add(4 * time.Second))
		var lenBuf [2]byte
		binary.BigEndian.PutUint16(lenBuf[:], uint16(len(q)))
		if _, err := conn.Write(append(lenBuf[:], q...)); err != nil {
			lastErr = err
			conn.Close()
			continue
		}
		if _, err := io.ReadFull(conn, lenBuf[:]); err != nil {
			lastErr = err
			conn.Close()
			continue
		}
		resp := make([]byte, binary.BigEndian.Uint16(lenBuf[:]))
		_, err = io.ReadFull(conn, resp)
		conn.Close()
		if err != nil {
			lastErr = err
			continue
		}
		ips, err := parseAAnswers(resp)
		if err == nil && len(ips) > 0 {
			return ips, nil
		}
		lastErr = err
	}
	if ips, err := net.DefaultResolver.LookupIP(ctx, "ip4", fqdn); err == nil && len(ips) > 0 {
		return ips, nil
	} else if err != nil {
		lastErr = err
	}
	return nil, fmt.Errorf("sstp: 直连解析 %s 失败: %v", fqdn, lastErr)
}

func parseAAnswers(resp []byte) ([]net.IP, error) {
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
	return ips, nil
}
