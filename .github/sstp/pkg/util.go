package sstp

import crand "crypto/rand"

func randRead(b []byte) { if _, err := crand.Read(b); err != nil { panic(err) } }
