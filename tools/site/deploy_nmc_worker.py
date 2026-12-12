# -*- coding: utf-8 -*-
"""部署网易云同源代理 Worker 到 Cloudflare，并绑定官网路由。

用法：
    CF_TOKEN=<token> python tools/site/deploy_nmc_worker.py

读写：
    Worker 脚本：hbmzz-nmc
    路由：       hbm-zz.ysbdwz.dpdns.org/music-api/*
"""
import io
import json
import os
import sys

import requests

ACCOUNT = '8036d4879570a30a2b5abe4fbec5e503'
ZONE = '68ad99f733168a83d7670593725c1453'
SCRIPT = 'hbmzz-nmc'
ROUTE_PATTERN = 'hbm-zz.ysbdwz.dpdns.org/music-api/*'
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
WORKER = os.path.join(ROOT, 'tools', 'site', 'nmc-worker.js')

API = 'https://api.cloudflare.com/client/v4'


def main():
    token = os.environ.get('CF_TOKEN', '')
    if not token:
        sys.exit('CF_TOKEN 未设置')
    headers = {'Authorization': 'Bearer ' + token}

    with io.open(WORKER, 'rb') as f:
        code = f.read()

    # 1) 上传 Worker 脚本（module 语法用 addEventListener，走 service-worker 格式）
    url = '%s/accounts/%s/workers/scripts/%s' % (API, ACCOUNT, SCRIPT)
    up_headers = dict(headers)
    up_headers['Content-Type'] = 'application/javascript'
    resp = requests.put(url, headers=up_headers,
                        data=code,
                        params={'name': SCRIPT},
                        timeout=120)
    print('PUT script HTTP', resp.status_code)
    try:
        d = resp.json()
        print('  success:', d.get('success'))
        if not d.get('success'):
            print('  errors:', json.dumps(d.get('errors'), ensure_ascii=False))
            return 1
    except Exception:
        print('  raw:', resp.text[:400])
        return 1

    # 2) 找已有同模式路由，避免重复创建
    rlist = '%s/zones/%s/workers/routes' % (API, ZONE)
    routes = requests.get(rlist, headers=headers, timeout=60).json()
    existing = None
    for r in (routes.get('result') or []):
        if r.get('pattern') == ROUTE_PATTERN:
            existing = r
            break

    if existing:
        rid = existing['id']
        patch = '%s/zones/%s/workers/routes/%s' % (API, ZONE, rid)
        resp = requests.put(patch, headers=headers,
                            json={'pattern': ROUTE_PATTERN, 'script': SCRIPT},
                            timeout=60)
        action = 'updated'
    else:
        create = '%s/zones/%s/workers/routes' % (API, ZONE)
        resp = requests.post(create, headers=headers,
                             json={'pattern': ROUTE_PATTERN, 'script': SCRIPT},
                             timeout=60)
        action = 'created'
    print('ROUTE', action, 'HTTP', resp.status_code)
    try:
        d = resp.json()
        print('  success:', d.get('success'))
        if not d.get('success'):
            print('  errors:', json.dumps(d.get('errors'), ensure_ascii=False))
            return 1
        print('  route:', d.get('result', {}).get('pattern'))
    except Exception:
        print('  raw:', resp.text[:400])
        return 1

    print('DONE — https://hbm-zz.ysbdwz.dpdns.org/music-api/search?s=test')
    return 0


if __name__ == '__main__':
    sys.exit(main())
