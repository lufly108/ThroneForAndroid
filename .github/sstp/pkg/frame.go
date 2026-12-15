package sstp

import (
	"encoding/binary"
	"errors"
)

// SSTP 控制消息类型
const (
	msgCallConnectRequest  = 1
	msgCallConnectAck      = 2
	msgCallConnectNak      = 3
	msgCallAbort           = 4
	msgCallDisconnect      = 5
	msgCallDisconnectAck   = 6
	msgCallEchoRequest     = 7
	msgCallEchoResponse    = 8
)

const attrEncapsulatedProtocol = 1

var (
	errShortPacket = errors.New("sstp: 数据包过短")
	errBadVersion  = errors.New("sstp: 版本字段异常")
)

// 控制包（type>=1）与数据包（type==0）统一用该结构
type packet struct {
	isControl bool
	msgType   uint16
	data      []byte // 控制包为属性区，数据包为 PPP 帧
}

// 写入 4 字节头 + 负载；控制包还需 6 字节（type+attrLen）
func buildControl(msgType uint16, attrs []byte) []byte {
	b := make([]byte, 10+len(attrs))
	b[0] = 0x10
	b[1] = 0x00
	binary.BigEndian.PutUint16(b[2:], uint16(10+len(attrs)))
	binary.BigEndian.PutUint16(b[4:], msgType)
	binary.LittleEndian.PutUint32(b[6:], uint32(len(attrs)))
	copy(b[10:], attrs)
	return b
}

// 数据包直接携带 PPP 帧（含 ff 03 地址控制字段）
func buildData(ppp []byte) []byte {
	b := make([]byte, 4+len(ppp))
	b[0] = 0x10
	b[1] = 0x00
	binary.BigEndian.PutUint16(b[2:], uint16(4+len(ppp)))
	copy(b[4:], ppp)
	return b
}

// parseHeader 只解析 4 字节头，返回总长与是否为控制包
func parseHeader(h []byte) (total int, isControl bool, err error) {
	if len(h) < 4 {
		return 0, false, errShortPacket
	}
	if h[0] != 0x10 {
		return 0, false, errBadVersion
	}
	total = int(binary.BigEndian.Uint16(h[2:]))
	if total < 4 {
		return 0, false, errShortPacket
	}
	return total, false, nil
}

// parseBody 在读取完负载后判定类型
func parseBody(body []byte) packet {
	if len(body) >= 6 {
		t := binary.BigEndian.Uint16(body[0:2])
		al := int(binary.LittleEndian.Uint32(body[2:6]))
		if t >= msgCallConnectRequest && t <= msgCallEchoResponse &&
			al == len(body)-6 {
			return packet{isControl: true, msgType: t, data: body[6:]}
		}
	}
	return packet{data: body}
}

// 属性：2 字节 id + 2 字节长度（含头）
func buildAttr(id uint16, val []byte) []byte {
	b := make([]byte, 4+len(val))
	binary.BigEndian.PutUint16(b[0:], id)
	binary.BigEndian.PutUint16(b[2:], uint16(4+len(val)))
	copy(b[4:], val)
	return b
}
