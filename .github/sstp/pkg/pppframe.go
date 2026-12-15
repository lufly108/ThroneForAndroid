package sstp

import "encoding/binary"

// PPP 协议号
const (
	protoIPv4  = 0x0021
	protoLCP   = 0xc021
	protoPAP   = 0xc023
	protoCHAP  = 0xc223
	protoIPCP  = 0x8021
	protoIPv6  = 0x0057
)

// PPP 代码
const (
	codeConfReq = 1
	codeConfAck = 2
	codeConfNak = 3
	codeConfRej = 4
	codeTermReq = 5
	codeTermAck = 6
	codeCodeRej = 7
	codeProtoRej = 8
	codeEchoReq = 9
	codeEchoRep = 10
)

const (
	chapChallenge = 1
	chapResponse  = 2
	chapSuccess   = 3
	chapFailure   = 4
)

const (
	papAuthReq = 1
	papAuthAck = 2
	papAuthNak = 3
)

// pppPacket 为已解析的 PPP 控制帧；数据帧只需 proto + payload
type pppPacket struct {
	proto   uint16
	code    byte
	id      byte
	payload []byte
}

// parsePPP 解析 SSTP 数据区（含/不含 ff 03 均可）
func parsePPP(b []byte) (pppPacket, []byte, bool) {
	p := pppPacket{}
	if len(b) >= 2 && b[0] == 0xff && b[1] == 0x03 {
		b = b[2:]
	}
	if len(b) < 2 {
		return p, nil, false
	}
	p.proto = binary.BigEndian.Uint16(b[:2])
	b = b[2:]
	switch p.proto {
	case protoLCP, protoPAP, protoCHAP, protoIPCP:
		if len(b) < 4 {
			return p, nil, false
		}
		p.code = b[0]
		p.id = b[1]
		l := int(binary.BigEndian.Uint16(b[2:]))
		if l < 4 || l > len(b) {
			return p, nil, false
		}
		p.payload = b[4:l]
		return p, nil, true
	default:
		return p, b, true
	}
}

// pppCtl 构造控制帧负载（不含协议号）
func pppCtl(code, id byte, data []byte) []byte {
	b := make([]byte, 4+len(data))
	b[0] = code
	b[1] = id
	binary.BigEndian.PutUint16(b[2:], uint16(4+len(data)))
	copy(b[4:], data)
	return b
}

// pppData 构造数据帧负载（含协议号，不含 ff 03）
func pppData(proto uint16, payload []byte) []byte {
	b := make([]byte, 2+len(payload))
	binary.BigEndian.PutUint16(b, proto)
	copy(b[2:], payload)
	return b
}
