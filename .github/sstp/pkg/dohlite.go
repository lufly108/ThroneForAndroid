//go:build with_sstp

package sstp

import (
	"bufio"
	"context"
	"crypto/tls"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/netip"
	"sync"
	"time"
)

var dohLiteCache sync.Map

// resolveDoH 并行查询多家国外 DoH（IP 直连，socket 经 protect），谁先回用谁。
// 国内 DNS 对 opengw.net 返回污染结果，必须加密解析。
// ResolveDoH 极简直连页用：并行 DoH 解析，dial 由调用方提供（带 protect）。
func ResolveDoH(ctx context.Context, dial func(ctx context.Context, addr string) (net.Conn, error), fqdn string) ([]netip.Addr, error) {
	if v, ok := dohLiteCache.Load(fqdn); ok {
		return v.([]netip.Addr), nil
	}
	servers := []struct{ ip, sni, path string }{
		{"1.1.1.1", "cloudflare-dns.com", "/dns-query?name=" + fqdn + "&type=A"},
		{"1.0.0.1", "cloudflare-dns.com", "/dns-query?name=" + fqdn + "&type=A"},
		{"104.128.62.173", "doh.dns.sb", "/dns-query?name=" + fqdn + "&type=A"},
		{"185.113.31.31", "dns.adguard-dns.com", "/resolve?name=" + fqdn + "&type=A"},
		{"8.8.8.8", "dns.google", "/resolve?name=" + fqdn + "&type=A"},
		{"9.9.9.9", "dns.quad9.net", "/dns-query?name=" + fqdn + "&type=A"},
	}
	type result struct {
		ips []netip.Addr
		err error
	}
	ctx, cancel := context.WithTimeout(ctx, 6*time.Second)
	defer cancel()
	ch := make(chan result, len(servers))
	for _, srv := range servers {
		go func(ip, sni, path string) {
			ips, err := queryDoH(ctx, dial, ip, sni, path)
			ch <- result{ips, err}
		}(srv.ip, srv.sni, srv.path)
	}
	var lastErr error
	for range servers {
		r := <-ch
		if r.err == nil && len(r.ips) > 0 {
			dohLiteCache.Store(fqdn, r.ips)
			return r.ips, nil
		}
		lastErr = r.err
	}
	return nil, fmt.Errorf("DoH 解析 %s 失败: %v", fqdn, lastErr)
}

func queryDoH(ctx context.Context, dial func(ctx context.Context, addr string) (net.Conn, error), ip, sni, path string) ([]netip.Addr, error) {
	dctx, cancel := context.WithTimeout(ctx, 6*time.Second)
	defer cancel()
	raw, err := dial(dctx, net.JoinHostPort(ip, "443"))
	if err != nil {
		return nil, err
	}
	tc := tls.Client(raw, &tls.Config{ServerName: sni, MinVersion: tls.VersionTLS12})
	_ = tc.SetDeadline(time.Now().Add(6 * time.Second))
	if err := tc.HandshakeContext(dctx); err != nil {
		raw.Close()
		return nil, err
	}
	req := "GET " + path + " HTTP/1.1\r\nHost: " + sni + "\r\nAccept: application/dns-json\r\nConnection: close\r\n\r\n"
	if _, err := tc.Write([]byte(req)); err != nil {
		tc.Close()
		return nil, err
	}
	resp, err := http.ReadResponse(bufio.NewReader(tc), nil)
	if err != nil {
		tc.Close()
		return nil, err
	}
	defer resp.Body.Close()
	body, err := io.ReadAll(io.LimitReader(resp.Body, 64*1024))
	if err != nil {
		return nil, err
	}
	var parsed struct {
		Answer []struct {
			Type int    `json:"type"`
			Data string `json:"data"`
		} `json:"Answer"`
	}
	if err := json.Unmarshal(body, &parsed); err != nil {
		return nil, err
	}
	var ips []netip.Addr
	for _, a := range parsed.Answer {
		if a.Type == 1 {
			if addr, err := netip.ParseAddr(a.Data); err == nil && addr.Is4() {
				ips = append(ips, addr)
			}
		}
	}
	if len(ips) == 0 {
		return nil, fmt.Errorf("无 A 记录")
	}
	return ips, nil
}
