"""Private standalone Nginx candidate config for Sync3D's isolated HTTPS receiver.

The renderer never starts or reconfigures a live service. Candidate binds only
to loopback, so public DNS/ingress/TLS and operations still require review.
"""
import argparse
import os
from pathlib import Path
import re
import stat

def safe_path(path):
    value = str(Path(path).resolve())
    if not re.fullmatch(r"/[A-Za-z0-9_./-]+", value):
        raise ValueError("Unsafe path for nginx config")
    return value

def render(directory, certificate, key, listen_port, upstream_port, proxy_secret):
    root = Path(directory).resolve()
    if not root.is_dir() or stat.S_IMODE(root.stat().st_mode) & 0o077:
        raise ValueError("Private deployment directory (0700) required")
    if not all(isinstance(p, int) and 1024 <= p <= 65535 for p in (listen_port,upstream_port)) or listen_port == upstream_port:
        raise ValueError("Distinct high-numbered ports required")
    if not re.fullmatch(r"[A-Za-z0-9_-]{43,128}", proxy_secret):
        raise ValueError("Independent ASCII URL-safe proxy secret required")
    # Secret is only in the private nginx file, never printed, never passed in
    # a CLI argument, never included in a CI artifact or an Android client.
    base = safe_path(root)
    cert = safe_path(certificate)
    private_key = safe_path(key)
    if not Path(cert).is_file() or not Path(private_key).is_file():
        raise ValueError("Missing TLS material")
    if stat.S_IMODE(Path(private_key).stat().st_mode) & 0o077:
        raise ValueError("TLS key must have private permissions")
    for child in ("client-body", "proxy-temp"):
        p=root/child
        p.mkdir(mode=0o700,exist_ok=True)
        if p.is_symlink() or stat.S_IMODE(p.stat().st_mode)&0o077:
            raise ValueError("Private non-symlink temp directories required")
    content = f"""daemon off;
worker_processes 1;
pid {base}/nginx.pid;
error_log {base}/nginx-error.log crit;
events {{ worker_connections 128; }}
http {{
    access_log off;
    server_tokens off;
    client_header_timeout 8s;
    client_body_timeout 8s;
    keepalive_timeout 5s;
    client_max_body_size 4k;
    client_body_temp_path {base}/client-body;
    proxy_temp_path {base}/proxy-temp;
    limit_req_zone $binary_remote_addr zone=sync3d_requests:1m rate=10r/s;
    limit_conn_zone $binary_remote_addr zone=sync3d_connections:1m;
    server {{
        listen 127.0.0.1:{listen_port} ssl;
        server_name _;
        ssl_certificate {cert};
        ssl_certificate_key {private_key};
        ssl_protocols TLSv1.2 TLSv1.3;
        ssl_session_tickets off;
        location = /v1/sync3d/reports {{
            if ($request_method != POST) {{ return 405; }}
            limit_req zone=sync3d_requests burst=25 nodelay;
            limit_conn sync3d_connections 5;
            limit_req_status 429;
            limit_conn_status 429;
            proxy_connect_timeout 3s;
            proxy_send_timeout 8s;
            proxy_read_timeout 12s;
            proxy_request_buffering on;
            proxy_http_version 1.1;
            proxy_set_header Connection "";
            proxy_set_header Host 127.0.0.1;
            proxy_set_header X-Sync3D-Proxy-Auth "{proxy_secret}";
            proxy_set_header X-Sync3D-Client-IP $remote_addr;
            proxy_set_header X-Forwarded-For "";
            proxy_set_header X-Real-IP "";
            proxy_set_header Forwarded "";
            proxy_pass http://127.0.0.1:{upstream_port};
        }}
        location / {{ return 404; }}
    }}
}}
"""
    # Refuse overwrites. Rotation/deployment requires an explicit new private
    # directory and review, not a silent edit of an existing service.
    config = root/"nginx.conf"
    fd=os.open(config,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
    with os.fdopen(fd,"w",encoding="utf-8") as file:
        file.write(content)
    return config

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory",required=True)
    parser.add_argument("--certificate",required=True)
    parser.add_argument("--key",required=True)
    parser.add_argument("--listen-port",required=True,type=int)
    parser.add_argument("--upstream-port",required=True,type=int)
    args=parser.parse_args()
    render(args.directory,args.certificate,args.key,args.listen_port,args.upstream_port,
           os.environ.get("SYNC3D_REPORT_PROXY_SECRET",""))
    print("Private loopback nginx configuration written; not deployed.")

if __name__=="__main__":
    main()
