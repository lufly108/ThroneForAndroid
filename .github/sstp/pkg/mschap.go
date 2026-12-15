package sstp

import (
	"crypto/des"
	"math/bits"
	crand "crypto/rand"
	"crypto/sha1"
	"unicode/utf16"
)

func ntPasswordHash(pw string) [16]byte {
	var raw []byte
	for _, r := range pw {
		u := utf16.Encode([]rune{r})
		for _, v := range u {
			raw = append(raw, byte(v), byte(v>>8))
		}
	}
	return md4sum(raw)
}

func oddParity(k [8]byte) [8]byte {
	var o [8]byte
	for i, b := range k {
		if bits.OnesCount8(b)%2 == 0 {
			o[i] = b ^ 0x01
		} else {
			o[i] = b
		}
	}
	return o
}

func challengeResponse(z [21]byte, chal [8]byte) [24]byte {
	var out [24]byte
	for i := 0; i < 3; i++ {
		var k [8]byte
		copy(k[:], z[i*7:i*7+7])
		k = oddParity(k)
		blk, err := des.NewCipher(k[:])
		if err != nil {
			return out
		}
		blk.Encrypt(out[i*8:], chal[:])
	}
	return out
}

func challengeHash(peer, auth [16]byte, user string) [8]byte {
	h := sha1.New()
	h.Write(peer[:])
	h.Write(auth[:])
	h.Write([]byte(user))
	var out [8]byte
	copy(out[:], h.Sum(nil))
	return out
}

// mschapResponse 生成 MS-CHAPv2 Response 的 49 字节 Value
func mschapResponse(user, pass string, authChal [16]byte) [49]byte {
	var out [49]byte
	var peer [16]byte
	crand.Read(peer[:])
	copy(out[0:16], peer[:])
	ch := challengeHash(peer, authChal, user)
	z := [21]byte{}
	ph := ntPasswordHash(pass)
	copy(z[:], ph[:])
	nt := challengeResponse(z, ch)
	copy(out[24:], nt[:])
	out[48] = 0
	return out
}
