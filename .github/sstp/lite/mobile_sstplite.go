//go:build with_sstp

package mobile

// 极简 SSTP 直连页的 gomobile 导出层。
// 数据面不经 sing-box：TUN 的 IP 包直接写进 SSTP/PPP 隧道，回包写回 TUN。
// 节点域名走并行 DoH 解析（防污染），拨号 socket 经 Kotlin 侧 VpnService.protect。

import (
	"context"
	"encoding/json"
	"fmt"
	"net"
	"os"
	"sync"
	"sync/atomic"
	"syscall"
	"time"

	sstp "ThroneCore/internal/protocol/sstp"
)

// SstpLiteProtector 由 Kotlin 实现：VpnService.protect(fd)。
type SstpLiteProtector interface {
	Protect(fd int32) bool
}

// SstpLiteListener 由 Kotlin 实现：状态与日志回调（任意线程）。
type SstpLiteListener interface {
	OnLog(msg string)
	OnState(state string)
}

var (
	liteMu       sync.Mutex
	liteConn     *sstp.Conn
	liteTun      *os.File
	liteListener SstpLiteListener
	liteCancel   context.CancelFunc
	liteUp       atomic.Int64
	liteDown     atomic.Int64
	liteStart    atomic.Int64
)

func liteLog(format string, args ...interface{}) {
	liteMu.Lock()
	l := liteListener
	liteMu.Unlock()
	if l != nil {
		l.OnLog(fmt.Sprintf(format, args...))
	}
}

func liteState(s string) {
	liteMu.Lock()
	l := liteListener
	liteMu.Unlock()
	if l != nil {
		l.OnState(s)
	}
}

// liteDialer 带 protect 的 TCP 拨号。
func liteDialer(protector SstpLiteProtector) func(ctx context.Context, addr string) (net.Conn, error) {
	return func(ctx context.Context, addr string) (net.Conn, error) {
		d := &net.Dialer{Timeout: 8 * time.Second}
		if protector != nil {
			d.Control = func(network, address string, c syscall.RawConn) error {
				return c.Control(func(fd uintptr) {
					protector.Protect(int32(fd))
				})
			}
		}
		return d.DialContext(ctx, "tcp", addr)
	}
}

// SstpLiteConnect 解析节点（域名走 DoH）并完成 SSTP/PPP 握手。
// 成功返回 JSON：{"localIP":"10.x.x.x","peerIP":"1.0.0.1","dns":["8.8.8.8"]}
// 之后 Kotlin 用 localIP 建立 TUN，再调用 SstpLiteRun(tunFd)。
func SstpLiteConnect(server string, port int32, username string, password string, protector SstpLiteProtector, listener SstpLiteListener) (string, error) {
	liteMu.Lock()
	if liteConn != nil {
		liteMu.Unlock()
		return "", fmt.Errorf("sstp-lite: 已有连接，先断开")
	}
	liteListener = listener
	ctx, cancel := context.WithTimeout(context.Background(), 45*time.Second)
	liteCancel = cancel
	liteMu.Unlock()
	defer cancel()

	if username == "" {
		username = "vpn"
	}
	if password == "" {
		password = "vpn"
	}
	dial := liteDialer(protector)

	host := server
	if net.ParseIP(server) == nil {
		liteLog("DoH 解析 %s …", server)
		ips, err := sstp.ResolveDoH(ctx, dial, server)
		if err != nil {
			liteLog("DoH 解析失败: %v", err)
			return "", err
		}
		host = ips[0].String()
		liteLog("解析到 %s", host)
	}
	liteLog("连接 %s:%d …", host, port)
	conn, err := sstp.Handshake(ctx, sstp.HandshakeOptions{
		Addr:     net.JoinHostPort(host, fmt.Sprint(port)),
		Host:     server,
		Username: username,
		Password: password,
		Insecure: true,
		Timeout:  12 * time.Second,
		DialFunc: func(ctx context.Context, addr string) (net.Conn, error) {
			dctx, dcancel := context.WithTimeout(ctx, 8*time.Second)
			defer dcancel()
			return dial(dctx, addr)
		},
	})
	if err != nil {
		liteLog("握手失败: %v", err)
		return "", err
	}
	liteMu.Lock()
	liteConn = conn
	liteMu.Unlock()
	dns := []string{}
	for _, d := range conn.DNS {
		dns = append(dns, d.String())
	}
	if len(dns) == 0 {
		dns = []string{"8.8.8.8"}
	}
	liteLog("隧道已建立 本端=%s 网关=%s DNS=%v", conn.LocalIP, conn.PeerIP, dns)
	out, _ := json.Marshal(map[string]interface{}{
		"localIP": conn.LocalIP.String(),
		"peerIP":  conn.PeerIP.String(),
		"dns":     dns,
	})
	return string(out), nil
}

// SstpLiteRun 在 TUN fd 与隧道之间双向转发 IP 包，阻塞直到断开/出错。
func SstpLiteRun(tunFd int32) error {
	liteMu.Lock()
	conn := liteConn
	liteMu.Unlock()
	if conn == nil {
		return fmt.Errorf("sstp-lite: 未连接")
	}
	tun := os.NewFile(uintptr(tunFd), "sstp-lite-tun")
	liteMu.Lock()
	liteTun = tun
	liteMu.Unlock()
	liteUp.Store(0)
	liteDown.Store(0)
	liteStart.Store(time.Now().Unix())
	liteState("connected")
	liteLog("数据面已启动（TUN 直通）")

	errCh := make(chan error, 2)
	// TUN -> 隧道
	go func() {
		buf := make([]byte, 32768)
		for {
			n, err := tun.Read(buf)
			if err != nil {
				errCh <- fmt.Errorf("TUN 读取结束: %w", err)
				return
			}
			if n == 0 {
				continue
			}
			liteUp.Add(int64(n))
			if _, err := conn.WritePacket(buf[:n]); err != nil {
				errCh <- fmt.Errorf("隧道写入失败: %w", err)
				return
			}
		}
	}()
	// 隧道 -> TUN
	go func() {
		buf := make([]byte, 32768)
		for {
			n, err := conn.ReadPacket(buf)
			if err != nil {
				errCh <- fmt.Errorf("隧道读取结束: %w", err)
				return
			}
			liteDown.Add(int64(n))
			if _, err := tun.Write(buf[:n]); err != nil {
				errCh <- fmt.Errorf("TUN 写入失败: %w", err)
				return
			}
		}
	}()
	err := <-errCh
	liteLog("%v", err)
	SstpLiteStop()
	liteState("disconnected")
	return err
}

// SstpLiteStop 断开隧道并关闭 TUN（可重复调用）。
func SstpLiteStop() {
	liteMu.Lock()
	conn, tun, cancel := liteConn, liteTun, liteCancel
	liteConn, liteTun, liteCancel = nil, nil, nil
	liteMu.Unlock()
	if cancel != nil {
		cancel()
	}
	if conn != nil {
		_ = conn.Close()
	}
	if tun != nil {
		_ = tun.Close()
	}
}

// SstpLiteConnected 是否已握手（隧道存在）。
func SstpLiteConnected() bool {
	liteMu.Lock()
	defer liteMu.Unlock()
	return liteConn != nil
}

// SstpLiteStats 返回 JSON：{"up":字节,"down":字节,"since":unix秒}
func SstpLiteStats() string {
	out, _ := json.Marshal(map[string]int64{
		"up": liteUp.Load(), "down": liteDown.Load(), "since": liteStart.Load(),
	})
	return string(out)
}
