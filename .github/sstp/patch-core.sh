#!/bin/bash
# 把 SSTP 出站打进 Throne 内核（在 app 仓库根目录执行）
set -euo pipefail
CORE_DIR=${1:?用法: patch-core.sh <Throne 仓库路径>}
HERE=$(cd "$(dirname "$0")" && pwd)
PKG="$CORE_DIR/core/internal/protocol/sstp"

mkdir -p "$PKG"
cp "$HERE"/pkg/*.go "$PKG"/
echo "[patch] 已复制 $(ls "$HERE"/pkg/*.go | wc -l) 个 Go 文件到 $PKG"
cp "$HERE/lite/mobile_sstplite.go" "$CORE_DIR/core/mobile/sstplite.go"
echo "[patch] 已放入 mobile/sstplite.go（极简直连页）"

python3 - "$CORE_DIR" <<'PY'
import sys, pathlib, re
core = pathlib.Path(sys.argv[1])

# 1) boxmain/context.go：先注册 SSTP 再建 ctx
p = core / 'core/internal/boxmain/context.go'
s = p.read_text()
if 'protocol/sstp' not in s:
    old = ('ctx = box.Context(ctx, include.InboundRegistry(), include.OutboundRegistry(), '
           'include.EndpointRegistry(), include.DNSTransportRegistry(), include.ServiceRegistry(), '
           'include.CertificateProviderRegistry())')
    new = ('outboundRegistry := include.OutboundRegistry()\n'
           '\tsstp.RegisterOutbound(outboundRegistry)\n'
           '\tctx = box.Context(ctx, include.InboundRegistry(), outboundRegistry, '
           'include.EndpointRegistry(), include.DNSTransportRegistry(), include.ServiceRegistry(), '
           'include.CertificateProviderRegistry())')
    assert old in s, 'context.go 里没找到 box.Context 那一行，版本可能变了'
    s = s.replace(old, new, 1)
    # 加 import
    m = re.search(r'import \(\n', s)
    assert m, 'context.go 没有 import 块'
    s = s[:m.end()] + '\tsstp "ThroneCore/internal/protocol/sstp"\n' + s[m.end():]
    p.write_text(s)
    print('[patch] context.go 已注册 sstp')

# 1b) mobile/context.go + boxmain/check.go：Android 实际走 mobile 的 newBoxContext，
#     只注册 boxmain 会导致 unknown outbound type: sstp
for rel in ('core/mobile/context.go', 'core/internal/boxmain/check.go'):
    p = core / rel
    s = p.read_text()
    if 'protocol/sstp' in s:
        continue
    assert 'include.OutboundRegistry()' in s, f'{rel} 里没找到 OutboundRegistry'
    s = s.replace('include.OutboundRegistry()', 'sstpOutboundRegistry()', 1)
    m = re.search(r'import \(\n', s)
    assert m, f'{rel} 没有 import 块'
    s = s[:m.end()] + '\tsstp "ThroneCore/internal/protocol/sstp"\n' + s[m.end():]
    s += ('\nfunc sstpOutboundRegistry() *outbound.Registry {\n'
          '\tregistry := include.OutboundRegistry()\n'
          '\tsstp.RegisterOutbound(registry)\n'
          '\treturn registry\n'
          '}\n')
    # outbound 包类型引用
    if '"github.com/sagernet/sing-box/adapter/outbound"' not in s:
        m = re.search(r'import \(\n', s)
        s = s[:m.end()] + '\t"github.com/sagernet/sing-box/adapter/outbound"\n' + s[m.end():]
    p.write_text(s)
    print(f'[patch] {rel} 已注册 sstp')

# 2) script/build_android.sh：TAGS 加 with_sstp
p = core / 'script/build_android.sh'
s = p.read_text()
if 'with_sstp' not in s:
    s2 = re.sub(r'^TAGS="([^"]*)"', lambda m: f'TAGS="{m.group(1)},with_sstp"', s, count=1, flags=re.M)
    assert s2 != s, 'build_android.sh 里没找到 TAGS= 行'
    p.write_text(s2)
    print('[patch] build_android.sh TAGS 已加 with_sstp')
PY

echo "[patch] 内核侧完成"
