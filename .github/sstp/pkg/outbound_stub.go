//go:build !with_sstp

package sstp

import (
	"context"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/adapter/outbound"
	"github.com/sagernet/sing-box/log"
	E "github.com/sagernet/sing/common/exceptions"
)

const TypeSstp = "sstp"

// OutboundOptions 未启用 with_sstp 时仍要能被 JSON 解析，出错信息才可读。
type OutboundOptions struct {
	Server      string `json:"server"`
	ServerPort  uint16 `json:"server_port"`
	Username    string `json:"username"`
	Password    string `json:"password"`
	ServerName  string `json:"server_name,omitempty"`
	Insecure    bool   `json:"insecure,omitempty"`
	MTU         uint32 `json:"mtu,omitempty"`
	IdleTimeout string `json:"idle_timeout,omitempty"`
}

func RegisterOutbound(registry *outbound.Registry) {
	outbound.Register[OutboundOptions](registry, TypeSstp,
		func(ctx context.Context, router adapter.Router, logger log.ContextLogger, tag string, options OutboundOptions) (adapter.Outbound, error) {
			return nil, E.New("sstp 未编译进本体，请用 -tags with_sstp 重新构建")
		})
}
