#!/usr/bin/env bash
# 一次把"推送"做全：源码 push（origin+mirror）→ 打 tag → GitHub release → 传 jar
#
# 用法:
#   scripts/push-release.sh <version> [副标题] [--notes-file <file>]
#
# 例:
#   scripts/push-release.sh 6.1.0 "地图还原器与画像拼装"
#   scripts/push-release.sh 6.1.0 "地图还原器与画像拼装" --notes-file /tmp/notes.md
#
# 说明:
#   - <version> 必须与 build.gradle 里的 version 一致，且 build/libs 下已有构建产物
#     （脚本不负责编译，避免在推送流程里混进构建失败）
#   - 没有 --notes-file 时，自动用上一个 tag 到 HEAD 的 commit 列表生成 release 正文
#   - 本机 curl 调 api.github.com 必须加 --ssl-no-revoke（schannel 吊销检查会失败），
#     并且要走 --noproxy '*'（本机 4896 代理已坏）
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

OWNER_REPO="YSB-NOYB/HBMZZ-MOD"
JAR_NAME="hbmzz"

VERSION="${1:-}"
TAG_TAIL=""
NOTES_FILE=""
ASSETS_ONLY=0

[ $# -gt 0 ] && shift
# 第二个位置参数才是副标题；以 -- 开头的是选项
if [ $# -gt 0 ] && [ "${1#--}" = "$1" ]; then
    TAG_TAIL="$1"
    shift
fi
while [ $# -gt 0 ]; do
    case "$1" in
        --notes-file) NOTES_FILE="${2:-}"; shift 2 ;;
        --assets-only) ASSETS_ONLY=1; shift ;;
        *) echo "未知参数: $1"; exit 1 ;;
    esac
done

if [ -z "$VERSION" ]; then
    echo "用法: scripts/push-release.sh <version> [副标题] [--notes-file <file>] [--assets-only]"
    exit 1
fi

TAG="v$VERSION"
BUILT_JAR="build/libs/$JAR_NAME-$VERSION.jar"
SOURCES_JAR="build/libs/$JAR_NAME-$VERSION-sources.jar"

# ---------- 0. 前置检查 ----------
GRADLE_VERSION="$(grep -m1 "^version = " build.gradle | sed "s/.*'\(.*\)'.*/\1/")"
echo "==> build.gradle version = $GRADLE_VERSION / 目标 release = $VERSION"
if [ "$GRADLE_VERSION" != "$VERSION" ]; then
    echo "!! build.gradle 版本是 $GRADLE_VERSION，与要发布的 $VERSION 不一致。"
    echo "   先改 build.gradle 的 version 再重新构建。"
    exit 1
fi

if [ ! -f "$BUILT_JAR" ]; then
    echo "!! 缺少构建产物: $BUILT_JAR"
    echo "   JAVA_HOME=D:/DSH/toolchain/jdk8/jdk8u512-b09 gradle build --offline --no-daemon"
    exit 1
fi

if [ "$ASSETS_ONLY" != "1" ] && git rev-parse -q --verify "refs/tags/$TAG" >/dev/null; then
    echo "!! tag $TAG 已存在，版本号必须 bump。（只想补传资产用 --assets-only）"
    exit 1
fi

# 绕过坏代理：后面所有 git / curl 都清掉代理变量
unset http_proxy https_proxy HTTP_PROXY HTTPS_PROXY ALL_PROXY all_proxy || true

GIT_QUIET="git"
git_push() { timeout 300 git -c http.postBuffer=524288000 push "$@"; }

TOKEN="$(printf 'protocol=https\nhost=github.com\n\n' | git credential fill 2>/dev/null | grep '^password=' | cut -d= -f2-)"
if [ -z "$TOKEN" ]; then
    echo "!! 拿不到 GitHub 凭据（git credential fill 为空），release 无法创建。"
    exit 1
fi

API="https://api.github.com/repos/$OWNER_REPO"
gh_api() { curl -s --noproxy '*' --ssl-no-revoke -m 60 \
    -H "Authorization: Bearer $TOKEN" \
    -H "Accept: application/vnd.github+json" \
    "$@"; }

# ---------- 1. 推源码 ----------
if [ "$ASSETS_ONLY" != "1" ]; then
BRANCH="$(git rev-parse --abbrev-ref HEAD)"
echo "==> push 源码到 origin/$BRANCH"
git_push origin "$BRANCH"
echo "==> push 源码到 mirror/$BRANCH"
git_push mirror "$BRANCH" || echo "!! mirror 源码推送失败，稍后单独重试"

# ---------- 2. 打 tag ----------
echo "==> 打 annotated tag $TAG"
git tag -a "$TAG" -m "HBMZZ $VERSION${TAG_TAIL:+ — $TAG_TAIL}"
echo "==> push tag 到 origin"
timeout 120 git push origin "$TAG" || echo "!! origin tag 推送失败"
echo "==> push tag 到 mirror"
timeout 120 git push mirror "$TAG" || echo "!! mirror tag 推送失败"
fi

# ---------- 3. 组装 release 正文 ----------
PREV_TAG="$(git describe --tags --abbrev=0 "$TAG^" 2>/dev/null || true)"
# 不用 mktemp + rm：本机的 rm 被 safe-delete 包装，路径带盘符会被拒绝并返回非 0，
# 在 set -e 下直接把脚本干掉（v6.1.0 第一次跑就栽在这）。统一放 build/ 下不删。
mkdir -p build
BODY_FILE="$REPO_ROOT/build/tmp-release-body.md"
RESP_FILE="$REPO_ROOT/build/tmp-release-payload.json"

if [ -n "$NOTES_FILE" ]; then
    cp "$NOTES_FILE" "$BODY_FILE"
else
    {
        echo "## HBMZZ $VERSION${TAG_TAIL:+ — $TAG_TAIL}"
        echo
        echo "面向 Minecraft 1.12.2 / Forge 14.23.5.2847。"
        echo
        if [ -n "$PREV_TAG" ]; then
            echo "### 自 $PREV_TAG 以来的改动"
            echo
            git log --no-merges --pretty=format:'- %s (`%h`)' "$PREV_TAG..$TAG"
            echo
        else
            echo "### 改动"
            echo
            git log -20 --no-merges --pretty=format:'- %s (`%h`)'
            echo
        fi
        echo
        echo "---"
        echo
        echo "| 文件 | 说明 |"
        echo "|---|---|"
        echo "| \`$JAR_NAME-$VERSION.jar\` | 放进 \`mods/\` 即可 |"
        echo "| \`$JAR_NAME-$VERSION-sources.jar\` | 源码，供参考/排查 |"
    } > "$BODY_FILE"
fi

# ---------- 4. 创建 / 查找 release ----------
RELEASE_NAME="HBMZZ $VERSION${TAG_TAIL:+ — $TAG_TAIL}"
if [ "$ASSETS_ONLY" = "1" ]; then
    echo "==> --assets-only：查已有 release $TAG"
    RELEASE_JSON="$(gh_api "$API/releases/tags/$TAG")"
else
    echo "==> 创建 GitHub release: $RELEASE_NAME"
    python - "$BODY_FILE" "$RELEASE_NAME" "$TAG" > "$RESP_FILE" <<'PY'
import json, sys
body_path, name, tag = sys.argv[1], sys.argv[2], sys.argv[3]
body = open(body_path, encoding='utf-8').read()
print(json.dumps({"tag_name": tag, "name": name, "body": body, "draft": False, "prerelease": False}, ensure_ascii=False))
PY
    RELEASE_JSON="$(gh_api -X POST -H "Content-Type: application/json" --data-binary @"$RESP_FILE" "$API/releases")"
fi
UPLOAD_URL="$(printf '%s' "$RELEASE_JSON" | python -c "import sys,json;d=json.load(sys.stdin);print(d.get('upload_url','').split('{')[0])" 2>/dev/null || true)"
HTML_URL="$(printf '%s' "$RELEASE_JSON" | python -c "import sys,json;d=json.load(sys.stdin);print(d.get('html_url',''))" 2>/dev/null || true)"

if [ -z "$UPLOAD_URL" ]; then
    echo "!! release 创建失败，API 返回："
    printf '%s\n' "$RELEASE_JSON" | head -c 800
    echo
    exit 1
fi

# 上传资产（已存在同名资产时 --assets-only 会报 422，属正常，按需先删）
upload() {
    local file="$1" name="$2"
    echo "==> 上传 $name ($(stat -c%s "$file") bytes)"
    # 大 jar 上传慢，给足超时
    curl -s --noproxy '*' --ssl-no-revoke -m 600 \
        -H "Authorization: Bearer $TOKEN" \
        -H "Accept: application/vnd.github+json" \
        -H "Content-Type: application/octet-stream" \
        --data-binary @"$file" "$UPLOAD_URL?name=$name" \
        | python -c "import sys,json;d=json.load(sys.stdin);print('   ok:',d.get('browser_download_url') or d.get('message'))" || true
}

upload "$BUILT_JAR" "$JAR_NAME-$VERSION.jar"
if [ -f "$SOURCES_JAR" ]; then
    upload "$SOURCES_JAR" "$JAR_NAME-$VERSION-sources.jar"
else
    echo "!! 没有 sources jar，跳过（如需，构建时加 sourcesJar）"
fi

# ---------- 6. 收尾核对 ----------
echo
echo "==> 核对"
echo -n "local  : "; git rev-parse HEAD
LOCAL_SHA="$(git rev-parse HEAD)"
echo -n "origin : "; timeout 60 git ls-remote origin HEAD 2>/dev/null | head -1
echo -n "mirror : "; timeout 60 git ls-remote mirror HEAD 2>/dev/null | head -1
echo -n "tag    : "; timeout 60 git ls-remote origin "refs/tags/$TAG" 2>/dev/null || echo "(查询超时)"
echo "release: $HTML_URL"
echo
echo "本地 HEAD = $LOCAL_SHA"
