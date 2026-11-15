#!/usr/bin/env python3
"""Read-only source contract check; does not build or modify host networking."""
from pathlib import Path
import re
import json

ROOT = Path(__file__).resolve().parent.parent


def main():
    fwmark = (ROOT / 'source/system/netd/include/Fwmark.h').read_text()
    fields = re.findall(r'\b(?:unsigned|bool|Permission)\s+(\w+)\s*:\s*(\d+)\s*;', fwmark)
    expected = [('netId', 16), ('explicitlySelected', 1), ('protectedFromVpn', 1),
                ('permission', 2), ('uidBillingDone', 1), ('reserved', 7), ('auroraProxy', 1),
                ('vendor', 2), ('ingress_cpu_wakeup', 1)]
    actual = [(name, int(width)) for name, width in fields]
    if actual != expected:
        raise RuntimeError('netd fwmark layout changed; review proxy allocation before porting')
    planner = (ROOT / 'vendor/auroraos/interconnect/proxy/policy/routing.go').read_text()
    mark = re.search(r'const proxyMark = "(0x[0-9a-f]+)/\1"', planner)
    if not mark or int(mark[1], 16) != 1 << 28:
        raise RuntimeError('Proxy mark no longer matches reviewed netd reserved bit')
    if 'const clearProxyMark = "0x0/0x10000000"' not in planner:
        raise RuntimeError('Proxy clear mask changed')
    route = (ROOT / 'source/system/netd/server/RouteController.h').read_text()
    priorities = [int(n) for n in re.findall(r'constexpr int32_t RULE_PRIORITY_\w+\s*=\s*(\d+)', route)]
    if not priorities or min(priorities) != 10000:
        raise RuntimeError('netd route priority boundary changed; review proxy priority allocation')
    reservation = json.loads((ROOT / 'vendor/auroraos/interconnect/proxy/runtime/reservation.json').read_text())
    fields = {'table_min':'AURORA_PROXY_TABLE_MIN', 'table_max':'AURORA_PROXY_TABLE_MAX',
              'priority_min':'AURORA_PROXY_PRIORITY_MIN', 'priority_max':'AURORA_PROXY_PRIORITY_MAX'}
    for key, name in fields.items():
        match = re.search(r'constexpr (?:uint32_t|int32_t) ' + name + r' = (\d+);', route)
        if not match or int(match[1]) != reservation[key]:
            raise RuntimeError('ROM resource descriptor differs from netd reservation: ' + key)
    if reservation['mark'] != '0x10000000/0x10000000':
        raise RuntimeError('ROM resource descriptor mark differs')
    if not (255 < reservation['table_min'] <= reservation['table_max'] < 1000
            and 0 < reservation['priority_min'] <= reservation['priority_max'] < 10000):
        raise RuntimeError('Invalid reserved resource bounds')
    importer = (ROOT / 'vendor/auroraos/interconnect/proxy/config-import/main.go').read_text()
    port = re.search(r'const proxyPort = (\d+)', importer) or re.search(r'"tproxy-port":\s*(\d+)', importer)
    if not port or '--on-port ' + port[1] not in planner:
        raise RuntimeError('Proxy listener and routing port differ')
    if '"tproxy-port":' in importer:
        raise RuntimeError('Global tproxy listener cannot provide both loopback IP families')
    for address in ('127.0.0.1', '::1'):
        pattern = r'"type":\s*"tproxy",\s*"listen":\s*"' + re.escape(address) + r'",\s*"port":\s*proxyPort,\s*"udp":\s*true'
        if not re.search(pattern, importer):
            raise RuntimeError('Missing explicit TCP/UDP loopback listener: ' + address)
    print('PASS: source fwmark layout, owned mark mask, route priority boundary, explicit IPv4/IPv6 TCP/UDP listeners')
    print('Not verified: image packaging, live table allocation, Go type checking, kernel routing or DNS')


if __name__ == '__main__':
    main()
