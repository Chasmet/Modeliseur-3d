"""End-to-end integration of actual nginx, TLS, the Python receiver and SQLite.
Only disposable processes, certificates, secrets, ports and synthetic reports.
"""
import hashlib
import hmac
import http.client
import json
import os
from pathlib import Path
import secrets
import shutil
import socket
import sqlite3
import ssl
import stat
import subprocess
import sys
import tempfile
import time
import unittest
import uuid
from nginx_proxy import render

RECEIVER = Path(__file__).resolve().parents[1] / "receiver.py"
PATH = "/v1/sync3d/reports"

def free_port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1",0))
        return sock.getsockname()[1]

def wait_port(port,process):
    for _ in range(150):
        if process.poll() is not None:
            raise RuntimeError("Disposable service exited before listening")
        try:
            with socket.create_connection(("127.0.0.1",port),timeout=.2):
                return
        except OSError:
            time.sleep(.1)
    raise RuntimeError("Disposable service did not start")

def stop(process):
    if process is not None and process.poll() is None:
        process.terminate()
        try:
            process.wait(10)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(5)

class ActualProxyTest(unittest.TestCase):
    def setUp(self):
        self.nginx=shutil.which("nginx")
        self.assertIsNotNone(self.nginx,"nginx required: do not skip real proxy test")
        self.tmp=tempfile.TemporaryDirectory(prefix="sync3d-proxy-test-")
        self.addCleanup(self.tmp.cleanup)
        self.root=Path(self.tmp.name)
        self.db=self.root/"inbox.sqlite"
        self.cert=self.root/"cert.pem"
        self.key=self.root/"key.pem"
        subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-nodes","-days","1",
                        "-subj","/CN=Sync3D disposable proxy fixture","-addext","subjectAltName=IP:127.0.0.1",
                        "-keyout",str(self.key),"-out",str(self.cert)],check=True,
                       stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
        self.key.chmod(0o600)
        self.rate=secrets.token_urlsafe(32)
        self.proxy=secrets.token_urlsafe(32)
        self.assertNotEqual(self.rate,self.proxy)
        self.env=os.environ.copy()
        self.env.update(SYNC3D_REPORT_RATE_SECRET=self.rate,SYNC3D_REPORT_PROXY_SECRET=self.proxy)
        self.backend_port=free_port()
        self.proxy_port=free_port()
        while self.proxy_port==self.backend_port:
            self.proxy_port=free_port()
        self.backend=None
        self.addCleanup(lambda:stop(self.backend))
        self.start_backend()
        path=render(self.root,self.cert,self.key,self.proxy_port,self.backend_port,self.proxy)
        self.assertEqual(stat.S_IMODE(path.stat().st_mode),0o600)
        # nginx -T would dump the private header secret; never use it.
        subprocess.run([self.nginx,"-p",str(self.root)+"/","-c",str(path),"-t"],
                       stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,check=True)
        self.nginx_process=subprocess.Popen([self.nginx,"-p",str(self.root)+"/","-c",str(path)],
                                            stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
        self.addCleanup(lambda:stop(self.nginx_process))
        wait_port(self.proxy_port,self.nginx_process)
        self.trust=ssl.create_default_context(cafile=str(self.cert))
        self.report={"report_id":str(uuid.uuid4()),"category":"other","surface":"photo",
                     "comment":"Synthetic proxy integration fixture","app_version":"6.19.0"}

    def start_backend(self):
        self.backend=subprocess.Popen([sys.executable,str(RECEIVER),"--db",str(self.db),
                                       "serve","--behind-proxy","--port",str(self.backend_port)],
                                      env=self.env, stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
        wait_port(self.backend_port,self.backend)

    def cli(self,*args,stdin=None):
        # Actual operator CLI, never a public endpoint; only fixture database.
        result=subprocess.run([sys.executable,str(RECEIVER),"--db",str(self.db),*args],
                              env=self.env,input=stdin,text=True,stdout=subprocess.PIPE,
                              stderr=subprocess.PIPE,timeout=10,check=True)
        return result.stdout

    def request(self,method="POST",path=PATH,body=None,spoof=False,trust=True,direct=False):
        if body is None and method=="POST":
            body=json.dumps(self.report).encode()
        elif body is None:
            body=b""
        conn=(http.client.HTTPConnection("127.0.0.1",self.backend_port,timeout=10) if direct else
            http.client.HTTPSConnection("127.0.0.1",self.proxy_port,timeout=15,
                                        context=self.trust if trust else ssl.create_default_context()))
        try:
            conn.putrequest(method,path)
            conn.putheader("Content-Type","application/json")
            conn.putheader("Content-Length",str(len(body)))
            if spoof:
                # The public reverse proxy must overwrite duplicates and forged IPs.
                conn.putheader("X-Sync3D-Proxy-Auth","forged")
                conn.putheader("X-Sync3D-Proxy-Auth","forged-again")
                conn.putheader("X-Sync3D-Client-IP","192.0.2.45")
                conn.putheader("X-Sync3D-Client-IP","198.51.100.89")
                conn.putheader("X-Forwarded-For","203.0.113.15")
            conn.endheaders(body)
            response=conn.getresponse()
            raw=response.read(32768)
            self.assertNotIn(self.proxy.encode(),raw)
            self.assertNotIn(self.rate.encode(),raw)
            return response.status,raw
        finally:
            conn.close()

    def test_actual_tls_proxy_ingress_and_private_review(self):
        with self.assertRaises(ssl.SSLCertVerificationError):
            self.request(trust=False)
        self.assertEqual(self.request(direct=True)[0],403)
        status,body=self.request(spoof=True)
        self.assertEqual(status,201)
        self.assertEqual(json.loads(body),{"report_id":self.report["report_id"],"status":"received"})
        self.assertEqual(self.request(spoof=True)[0],200)

        other=dict(self.report,report_id=str(uuid.uuid4()),comment="Second synthetic fixture")
        self.assertEqual(self.request(body=json.dumps(other).encode())[0],201)
        self.assertEqual(self.request(body=b"x"*4097)[0],413)
        self.assertEqual(self.request(method="GET")[0],405)
        self.assertEqual(self.request(method="GET",path="/pending")[0],404)
        self.assertEqual(self.request(path=PATH+"?unexpected=1")[0],404)
        self.assertEqual(self.request(body=json.dumps(dict(self.report,comment="conflicting")).encode())[0],409)

        with sqlite3.connect(self.db) as db:
            rows=db.execute("SELECT id,status FROM reports ORDER BY id").fetchall()
            self.assertEqual(sorted(rows),sorted([(self.report["report_id"],"pending"),(other["report_id"],"pending")]))
            buckets=db.execute("SELECT DISTINCT bucket FROM rate").fetchall()
            self.assertEqual(len(buckets),1)
            day=int(time.time())//86400
            expected={hmac.new(self.rate.encode(),(str(d)+":127.0.0.1").encode(),hashlib.sha256).hexdigest() for d in (day,day-1)}
            self.assertIn(buckets[0][0],expected)
        self.assertEqual(stat.S_IMODE(self.db.stat().st_mode),0o600)

        # Real backend restart with same private SQLite file, no fake receipt.
        stop(self.backend)
        self.start_backend()
        self.assertEqual(self.request()[0],200)
        rid=self.report["report_id"]
        self.assertEqual(len(json.loads(self.cli("pending"))),2)
        self.cli("resolve",rid,"action_required",stdin="Synthetic review: needs follow-up")
        self.assertEqual(json.loads(self.cli("pending"))[0]["status"],"action_required")
        self.cli("resolve",rid,"reviewed",stdin="Synthetic review resolved")
        pending=json.loads(self.cli("pending"))
        self.assertEqual([x["id"] for x in pending],[other["report_id"]])
        history=json.loads(self.cli("history",rid))
        self.assertEqual([r["status"] for r in history],["action_required","reviewed"])
        self.assertEqual(self.request(method="GET",path="/history/"+rid)[0],404)
        print("Real HTTPS proxy, forged headers replaced, durable restart, private operator reviews and closed public routes verified.")

    def test_renderer_rejects_bad_inputs_without_leaking_secret(self):
        with self.assertRaises(ValueError):
            render(self.root,self.cert,self.key,12345,12346,"injected; invalid")
        with self.assertRaises(FileExistsError):
            render(self.root,self.cert,self.key,self.proxy_port,self.backend_port,self.proxy)

if __name__=="__main__":
    unittest.main(verbosity=2)
