#!/bin/bash
# Kiana Edge - GitHub 推送脚本
# 用法：先在浏览器创建仓库，然后运行此脚本
#
# 步骤 1：点击此链接创建仓库（不要勾选 README/gitignore/license）：
#   https://github.com/new?name=kiana-edge&description=Kiana%20Edge%20-%20Extreme%20Industrial%20Crawler%20Architecture&visibility=public
#
# 步骤 2：运行此脚本
#   cd /workspace/kiana-next && bash push-to-github.sh

set -e

echo "=== Kiana Edge GitHub 推送 ==="
echo ""

# 检查远程仓库是否已存在
if curl -sf -o /dev/null -H "Authorization: token $(git config credential.helper | head -1 && cat ~/.git-credentials | grep github.com | sed 's|https://[^:]*:||;s|@.*||')" https://api.github.com/repos/pingguozhu071-sys/kiana-edge 2>/dev/null; then
    echo "[OK] 仓库已存在，开始推送..."
else
    echo "[ERROR] 仓库不存在！请先创建："
    echo "  https://github.com/new?name=kiana-edge&description=Kiana%20Edge&visibility=public"
    echo ""
    echo "  创建时不要勾选 README / .gitignore / license（避免冲突）"
    exit 1
fi

echo ""
echo "推送代码到 GitHub..."
git push -u origin master

echo ""
echo "=== 推送完成 ==="
echo "仓库地址: https://github.com/pingguozhu071-sys/kiana-edge"
echo ""
echo "代码结构:"
echo "  cloudflare/    - Cloudflare Workers 后端（已部署到生产环境）"
echo "  android/       - Android 客户端（Kotlin + Compose）"
echo "  rust-core/     - Rust 核心引擎（HTTP + Bloom Filter）"
echo "  python-crawler/- Python 异步爬虫（aiohttp + lxml）"
echo "  proto/         - gRPC 协议定义"
