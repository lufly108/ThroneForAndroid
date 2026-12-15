//go:build with_sstp

package sstp

import (
	"context"
	"crypto/tls"
	"encoding/json"
	"fmt"
	"bufio"
	"io"
	"net/http"
	"sync"
	"net/netip"
	"time"

	M "github.com/sagernet/sing/common/metadata"
	N "github.com/sagernet/sing/common/network"
)

// resolveDoH 经 DoH（dns.google / cloudflare-dns.com，IP 直连）解析 A 记录。
// 国内普通 DNS 对 opengw.net 返回污染结果，必须走加密 DNS。
var dohCache sync.Map // fqdn -> []netip.Addr

func (o *Outbound) resolveDoH(ctx context.Context, fqdn string) ([]netip.Addr, error) {
	if v, ok := dohCache.Load(fqdn); ok {
		return v.([]netip.Addr), nil
	}
	// 国外 DoH 结果可信；国内 DoH 对 opengw 返回污染结果，放最后。全部并行，谁先回用谁。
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
			ips, err := o.queryDoH(ctx, ip, sni, path)
			ch <- result{ips, err}
		}(srv.ip, srv.sni, srv.path)
	}
	var lastErr error
	for range servers {
		r := <-ch
		if r.err == nil && len(r.ips) > 0 {
			dohCache.Store(fqdn, r.ips)
			return r.ips, nil
		}
		lastErr = r.err
	}
	return nil, fmt.Errorf("sstp: DoH 解析 %s 失败: %v", fqdn, lastErr)
}

func (o *Outbound) queryDoH(ctx context.Context, ip, sni, path string) ([]netip.Addr, error) {
	dctx, cancel := context.WithTimeout(ctx, 6*time.Second)
	defer cancel()
	raw, err := o.dialer.DialContext(dctx, N.NetworkTCP, M.ParseSocksaddrHostPort(ip, 443))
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

