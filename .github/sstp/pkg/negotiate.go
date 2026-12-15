package sstp

import (
	"encoding/binary"
	"errors"
	"fmt"
	"math/rand"
	"net"
	"time"
)

type negotiator struct {
	conn *Conn
	user string
	pass string

	localIP  net.IP
	peerIP   net.IP
	dns      []net.IP
	peerName string

	serverAuth uint16
	deferQ     []queuedFrame
}

type queuedFrame struct {
	p     pppPacket
	proto []byte
}

func (n *negotiator) next(timeout time.Duration) (pppPacket, []byte, bool, error) {
	if len(n.deferQ) > 0 {
		q := n.deferQ[0]
		n.deferQ = n.deferQ[1:]
		return q.p, q.proto, true, nil
	}
	pkt, err := n.conn.readPacket(timeout)
	if err != nil {
		return pppPacket{}, nil, false, err
	}
	if pkt.isControl {
		if pkt.msgType == msgCallEchoRequest {
			_ = n.conn.writePacket(buildControl(msgCallEchoResponse, nil))
		}
		return pppPacket{}, nil, false, nil
	}
	p, payload, ok := parsePPP(pkt.data)
	if !ok {
		return pppPacket{}, nil, false, nil
	}
	return p, payload, true, nil
}

func (n *negotiator) send(proto uint16, payload []byte) error {
	return n.conn.sendPPP(proto, payload)
}

// ---- LCP ----

func optTLV(t byte, v []byte) []byte {
	b := make([]byte, 2+len(v))
	b[0] = t
	b[1] = byte(2 + len(v))
	copy(b[2:], v)
	return b
}

func walkTLV(b []byte, fn func(t byte, v []byte)) {
	for p := 0; p+2 <= len(b); {
		l := int(b[p+1])
		if l < 2 || p+l > len(b) {
			return
		}
		fn(b[p], b[p+2:p+l])
		p += l
	}
}

// 我方 LCP 选项：只要 MRU。ACCM/Magic 会被部分服务端拒绝并触发重协商，增加不确定性。
func ourLCPOptions() []byte {
	return optTLV(1, []byte{0x05, 0xdc})
}

// splitOptions 判断服务端选项是否可全接受
func hasRejectable(b []byte) (rej []byte) {
	walkTLV(b, func(t byte, v []byte) {
		switch t {
		case 1, 2, 3, 4, 5:
			// MRU / ACCM / 认证 / 魔数 / 质量协议：接受
		default:
			rej = append(rej, optTLV(t, v)...)
		}
	})
	return
}

func (n *negotiator) lcp() error {
	id := byte(rand.Intn(256))
	ourDone, peerDone := false, false
	if err := n.send(protoLCP, pppCtl(codeConfReq, id, ourLCPOptions())); err != nil {
		return err
	}
	deadline := time.Now().Add(30 * time.Second)
	for time.Now().Before(deadline) && !(ourDone && peerDone) {
		p, _, ok, err := n.next(10 * time.Second)
		if err != nil {
			return fmt.Errorf("sstp: LCP 阶段失败: %w", err)
		}
		if !ok || p.proto != protoLCP {
			if ok {
				n.deferQ = append(n.deferQ, queuedFrame{p: p})
			}
			continue
		}
		switch p.code {
		case codeConfReq:
			walkTLV(p.payload, func(t byte, v []byte) {
				if t == 3 && len(v) == 2 {
					n.serverAuth = binary.BigEndian.Uint16(v)
				}
			})
			if rej := hasRejectable(p.payload); len(rej) > 0 {
				_ = n.send(protoLCP, pppCtl(codeConfRej, p.id, rej))
			} else {
				_ = n.send(protoLCP, pppCtl(codeConfAck, p.id, p.payload))
				peerDone = true
			}
		case codeConfAck:
			ourDone = true
		case codeConfNak:
			id = byte(rand.Intn(256))
			_ = n.send(protoLCP, pppCtl(codeConfReq, id, ourLCPOptions()))
		case codeConfRej:
			id = byte(rand.Intn(256))
			_ = n.send(protoLCP, pppCtl(codeConfReq, id, ourLCPOptions()))
		case codeEchoReq:
			_ = n.send(protoLCP, pppCtl(codeEchoRep, p.id, p.payload))
		case codeTermReq:
			_ = n.send(protoLCP, pppCtl(codeTermAck, p.id, nil))
			return errors.New("sstp: 服务端终止 LCP")
		}
	}
	if !(ourDone && peerDone) {
		return fmt.Errorf("sstp: LCP 未完成 (我方=%v 对端=%v)", ourDone, peerDone)
	}
	return nil
}

// ---- 认证（PAP / MS-CHAPv2）----

func (n *negotiator) auth() error {
	switch n.serverAuth {
	case protoPAP:
		msg := append([]byte{byte(len(n.user))}, n.user...)
		msg = append(msg, byte(len(n.pass)))
		msg = append(msg, n.pass...)
		if err := n.send(protoPAP, pppCtl(papAuthReq, byte(rand.Intn(256)), msg)); err != nil {
			return err
		}
	case protoCHAP:
		// 等待服务端 Challenge
	default:
		return nil // 无需认证
	}

	deadline := time.Now().Add(40 * time.Second)
	for time.Now().Before(deadline) {
		p, _, ok, err := n.next(12 * time.Second)
		if err != nil {
			return fmt.Errorf("sstp: 认证阶段失败: %w", err)
		}
		if !ok {
			continue
		}
		switch p.proto {
		case protoLCP:
			switch p.code {
			case codeEchoReq:
				_ = n.send(protoLCP, pppCtl(codeEchoRep, p.id, p.payload))
			case codeConfReq:
				if rej := hasRejectable(p.payload); len(rej) > 0 {
					_ = n.send(protoLCP, pppCtl(codeConfRej, p.id, rej))
				} else {
					_ = n.send(protoLCP, pppCtl(codeConfAck, p.id, p.payload))
				}
			}
		case protoPAP:
			switch p.code {
			case papAuthAck:
				return nil
			case papAuthNak:
				return fmt.Errorf("%w: PAP 被拒绝 %q", errAuthFailed, msgText(p.payload))
			}
		case protoCHAP:
			switch p.code {
			case chapChallenge:
				if len(p.payload) < 1 {
					return errors.New("sstp: CHAP 挑战格式错误")
				}
				vs := int(p.payload[0])
				if len(p.payload) < 1+vs {
					return errors.New("sstp: CHAP 挑战长度不符")
				}
				challenge := p.payload[1 : 1+vs]
				if vs != 16 {
					return fmt.Errorf("sstp: 仅支持 MS-CHAPv2（16 字节挑战），收到 %d", vs)
				}
				n.peerName = string(p.payload[1+vs:])
				var ach [16]byte
				copy(ach[:], challenge)
				resp := mschapResponse(n.user, n.pass, ach)
				body := append([]byte{49}, resp[:]...)
				body = append(body, n.user...)
				if err := n.send(protoCHAP, pppCtl(chapResponse, p.id, body)); err != nil {
					return err
				}
			case chapSuccess:
				return nil
			case chapFailure:
				return fmt.Errorf("%w: MS-CHAPv2 %q", errAuthFailed, msgText(p.payload))
			}
		}
	}
	return errors.New("sstp: 认证阶段超时")
}

func msgText(b []byte) string {
	if len(b) < 1 {
		return ""
	}
	return string(b[1:])
}

// ---- IPCP ----

func (n *negotiator) ipcp() error {
	id := byte(rand.Intn(256))
	opt := func(ip net.IP) []byte {
		var b []byte
		b = append(b, optTLV(3, ip4orZero(ip))...)
		return b
	}
	if err := n.send(protoIPCP, pppCtl(codeConfReq, id, opt(nil))); err != nil {
		return err
	}
	ourDone, peerDone := false, false
	deadline := time.Now().Add(30 * time.Second)
	for time.Now().Before(deadline) && !(ourDone && peerDone) {
		p, _, ok, err := n.next(10 * time.Second)
		if err != nil {
			return fmt.Errorf("sstp: IPCP 阶段失败: %w", err)
		}
		if !ok || p.proto != protoIPCP {
			if ok {
				n.deferQ = append(n.deferQ, queuedFrame{p: p})
			}
			continue
		}
		switch p.code {
		case codeConfReq:
			_ = n.send(protoIPCP, pppCtl(codeConfAck, p.id, p.payload))
			walkTLV(p.payload, func(t byte, v []byte) {
				if t == 3 && len(v) == 4 {
					n.peerIP = net.IP(append([]byte(nil), v...))
				}
			})
			peerDone = true
		case codeConfAck:
			ourDone = true
		case codeConfNak:
			walkTLV(p.payload, func(t byte, v []byte) {
				if len(v) != 4 {
					return
				}
				switch t {
				case 3:
					n.localIP = net.IP(append([]byte(nil), v...))
				case 129:
					n.dns = append(n.dns, net.IP(append([]byte(nil), v...)))
				case 131:
					n.dns = append(n.dns, net.IP(append([]byte(nil), v...)))
				}
			})
			var b []byte
			b = append(b, optTLV(3, ip4orZero(n.localIP))...)
			if n.localIP != nil {
				for _, d := range n.dns {
					b = append(b, optTLV(129, d.To4())...)
				}
			}
			id = byte(rand.Intn(256))
			_ = n.send(protoIPCP, pppCtl(codeConfReq, id, b))
		case codeConfRej:
			id = byte(rand.Intn(256))
			_ = n.send(protoIPCP, pppCtl(codeConfReq, id, opt(nil)))
		case codeTermReq:
			_ = n.send(protoIPCP, pppCtl(codeTermAck, p.id, nil))
			return errors.New("sstp: 服务端终止 IPCP")
		}
	}
	if !(ourDone && peerDone) {
		return fmt.Errorf("sstp: IPCP 未完成 (我方=%v 对端=%v)", ourDone, peerDone)
	}
	return nil
}

func ip4orZero(ip net.IP) []byte {
	if v4 := ip.To4(); v4 != nil {
		return v4
	}
	return []byte{0, 0, 0, 0}
}
