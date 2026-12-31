package secretbox

import (
	"crypto/aes"
	"crypto/cipher"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"errors"
	"fmt"
	"strings"
)

const versionPrefix = "v1"

type Box struct {
	key   []byte
	keyID string
}

func New(key []byte, keyID string) (*Box, error) {
	if len(key) != 32 {
		return nil, errors.New("主密钥必须是 32 字节")
	}
	if keyID == "" {
		keyID = "k1"
	}
	if strings.Contains(keyID, ":") {
		return nil, errors.New("key_id 不能包含冒号")
	}
	copied := make([]byte, len(key))
	copy(copied, key)
	return &Box{key: copied, keyID: keyID}, nil
}

func (b *Box) KeyID() string {
	return b.keyID
}

func (b *Box) Seal(plaintext []byte, aad string) ([]byte, error) {
	block, err := aes.NewCipher(b.key)
	if err != nil {
		return nil, err
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil {
		return nil, err
	}
	nonce := make([]byte, gcm.NonceSize())
	if _, err := rand.Read(nonce); err != nil {
		return nil, err
	}
	sealed := gcm.Seal(nil, nonce, plaintext, []byte(aad))
	payload := make([]byte, 0, len(nonce)+len(sealed))
	payload = append(payload, nonce...)
	payload = append(payload, sealed...)
	encoded := base64.RawStdEncoding.EncodeToString(payload)
	return []byte(fmt.Sprintf("%s:%s:%s", versionPrefix, b.keyID, encoded)), nil
}

func (b *Box) Open(ciphertext []byte, aad string) ([]byte, error) {
	if len(ciphertext) == 0 {
		return nil, errors.New("密文为空")
	}
	parts := strings.SplitN(string(ciphertext), ":", 3)
	if len(parts) != 3 || parts[0] != versionPrefix {
		return nil, errors.New("密文格式不正确")
	}
	if parts[1] != b.keyID {
		return nil, fmt.Errorf("未知密钥版本 %s", parts[1])
	}
	payload, err := base64.RawStdEncoding.DecodeString(parts[2])
	if err != nil {
		return nil, err
	}
	block, err := aes.NewCipher(b.key)
	if err != nil {
		return nil, err
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil {
		return nil, err
	}
	if len(payload) < gcm.NonceSize() {
		return nil, errors.New("密文长度不正确")
	}
	nonce := payload[:gcm.NonceSize()]
	data := payload[gcm.NonceSize():]
	return gcm.Open(nil, nonce, data, []byte(aad))
}

func (b *Box) Derive(label string) []byte {
	mac := hmac.New(sha256.New, b.key)
	mac.Write([]byte("derive|" + label))
	return mac.Sum(nil)
}

func (b *Box) Sign(label string, data []byte) []byte {
	key := b.Derive(label)
	mac := hmac.New(sha256.New, key)
	mac.Write([]byte(label))
	mac.Write([]byte("|"))
	mac.Write(data)
	return mac.Sum(nil)
}

func (b *Box) SignHex(label string, data []byte) string {
	return fmt.Sprintf("%x", b.Sign(label, data))
}

func (b *Box) EqualSign(label string, data []byte, expectedHex string) bool {
	got := b.Sign(label, data)
	expected, err := hexDecode(expectedHex)
	if err != nil || len(expected) != len(got) {
		return false
	}
	return hmac.Equal(got, expected)
}

func hexDecode(value string) ([]byte, error) {
	if len(value)%2 != 0 {
		return nil, errors.New("无效的十六进制")
	}
	out := make([]byte, len(value)/2)
	for i := 0; i < len(out); i++ {
		hi, ok := hexVal(value[i*2])
		if !ok {
			return nil, errors.New("无效的十六进制")
		}
		lo, ok := hexVal(value[i*2+1])
		if !ok {
			return nil, errors.New("无效的十六进制")
		}
		out[i] = hi<<4 | lo
	}
	return out, nil
}

func hexVal(c byte) (byte, bool) {
	switch {
	case c >= '0' && c <= '9':
		return c - '0', true
	case c >= 'a' && c <= 'f':
		return c - 'a' + 10, true
	case c >= 'A' && c <= 'F':
		return c - 'A' + 10, true
	default:
		return 0, false
	}
}
