#!/usr/bin/env python3
"""CI-only local HTTPS endpoint using the real report handler and real SQLite."""
import argparse
import os
import ssl
from http.server import ThreadingHTTPServer
from pathlib import Path
from receiver import Inbox, handler


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--db", required=True)
    parser.add_argument("--cert", required=True)
    parser.add_argument("--key", required=True)
    parser.add_argument("--port-file", required=True)
    args = parser.parse_args()
    inbox = Inbox(args.db)
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    context.load_cert_chain(args.cert, args.key)
    with ThreadingHTTPServer(("127.0.0.1", 0), handler(inbox, os.urandom(32))) as server:
        server.socket = context.wrap_socket(server.socket, server_side=True)
        Path(args.port_file).write_text(str(server.server_port), encoding="ascii")
        server.serve_forever()


if __name__ == "__main__":
    main()
