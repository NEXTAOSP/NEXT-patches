#!/usr/bin/env bash
# flclash 默认 HTTP 代理端口（如不同请修改）
export http_proxy="http://127.0.0.1:7890"
export https_proxy="http://127.0.0.1:7890"
export HTTP_PROXY="$http_proxy"
export HTTPS_PROXY="$https_proxy"
export ALL_PROXY="$http_proxy"
export GIT_HTTP_PROXY="$http_proxy"
export GIT_HTTPS_PROXY="$https_proxy"
export REPO_URL="https://mirrors.tuna.tsinghua.edu.cn/git/git-repo"
