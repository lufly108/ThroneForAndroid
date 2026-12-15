package sstp

import (
	"encoding/binary"
	"math/bits"
)

func md4sum(msg []byte) [16]byte {
	l := uint64(len(msg)) * 8
	m := make([]byte, 0, len(msg)+72)
	m = append(m, msg...)
	m = append(m, 0x80)
	for len(m)%64 != 56 {
		m = append(m, 0)
	}
	var lb [8]byte
	binary.LittleEndian.PutUint64(lb[:], l)
	m = append(m, lb[:]...)

	a, b, c, d := uint32(0x67452301), uint32(0xefcdab89), uint32(0x98badcfe), uint32(0x10325476)
	for i := 0; i < len(m); i += 64 {
		var x [16]uint32
		for j := 0; j < 16; j++ {
			x[j] = binary.LittleEndian.Uint32(m[i+j*4:])
		}
		aa, bb, cc, dd := a, b, c, d
		for j := 0; j < 16; j++ {
			t := bits.RotateLeft32(a+((b&c)|(^b&d))+x[j], 3)
			a, b, c, d = d, t, b, c
		}
		k2 := [16]int{0, 4, 8, 12, 1, 5, 9, 13, 2, 6, 10, 14, 3, 7, 11, 15}
		s2 := [4]int{3, 5, 9, 13}
		for j := 0; j < 16; j++ {
			t := bits.RotateLeft32(a+((b&c)|(b&d)|(c&d))+x[k2[j]]+0x5a827999, s2[j%4])
			a, b, c, d = d, t, b, c
		}
		k3 := [16]int{0, 8, 4, 12, 2, 10, 6, 14, 1, 9, 5, 13, 3, 11, 7, 15}
		s3 := [4]int{3, 9, 11, 15}
		for j := 0; j < 16; j++ {
			t := bits.RotateLeft32(a+(b^c^d)+x[k3[j]]+0x6ed9eba1, s3[j%4])
			a, b, c, d = d, t, b, c
		}
		a, b, c, d = a+aa, b+bb, c+cc, d+dd
	}
	var out [16]byte
	binary.LittleEndian.PutUint32(out[0:], a)
	binary.LittleEndian.PutUint32(out[4:], b)
	binary.LittleEndian.PutUint32(out[8:], c)
	binary.LittleEndian.PutUint32(out[12:], d)
	return out
}
