"""Sync3D: run locally with Python 3, JDK 17+ and authenticated gh.
Create inside an unlocked private vault. Back up the vault and store the
passphrase separately before provisioning GitHub. Never commit the vault.
"""
import argparse, base64, getpass, hashlib, os, pathlib, subprocess, sys
P = pathlib.Path
repo = "Chasmet/Modeliseur-3d"
alias = "sync3d-upload"
def run(*args, **kw):
    return subprocess.run(args, check=True, stdout=subprocess.PIPE, **kw).stdout

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["create","check","provision"])
    parser.add_argument("vault",type=P)
    parser.add_argument("--fingerprint")
    opts = parser.parse_args()
    folder = opts.vault.resolve(strict=True)
    if not folder.is_dir() or any((p/".git").exists() for p in (folder,*folder.parents)):
        sys.exit("Use a vault outside Git.")
    if not sys.stdin.isatty():
        sys.exit("Interactive terminal required.")
    os.umask(0o077)
    key = folder/"sync3d-upload.jks"
    cert = folder/"sync3d-upload.pem"
    record = folder/"Sync3D-certificat-public.txt"
    password = getpass.getpass("Mot de passe du JKS (20+ caractères ASCII) : ")
    if len(password)<20 or not password.isascii() or not password.isprintable() or password.strip()!=password:
        sys.exit("Invalid passphrase.")
    env = dict(os.environ, SYNC3D_KEYSTORE_PASSWORD=password, SYNC3D_KEY_PASSWORD=password,
               SYNC3D_KEY_ALIAS=alias, SYNC3D_KEYSTORE_PATH=str(key))
    base = ["-keystore",str(key),"-storetype","JKS","-alias",alias,
            "-storepass:env","SYNC3D_KEYSTORE_PASSWORD"]
    if opts.action=="create":
        if any(os.path.lexists(p) for p in (key,cert,record)):
            sys.exit("Existing identity. Use check.")
        if getpass.getpass("Confirmer : ")!=password:
            sys.exit("Mismatch.")
        run("keytool","-genkeypair",*base,"-keypass:env","SYNC3D_KEY_PASSWORD",
            "-keyalg","RSA","-keysize","3072","-sigalg","SHA256withRSA",
            "-validity","10950","-dname","CN=Sync3D Upload,O=Sync 30 Numerique,C=FR",env=env)
    der = run("keytool","-exportcert",*base,env=env)
    fp = hashlib.sha256(der).hexdigest()
    env["SYNC3D_UPLOAD_CERT_SHA256"]=fp
    run("java",str(P(__file__).with_name("VerifyUploadKey.java")),env=env)
    info = "com.sync30.sync3d\nAlias "+alias+"\nSHA-256 "+fp+"\nSHA-1 "+hashlib.sha1(der).hexdigest()+"\n"
    if opts.action=="create":
        with cert.open("xb") as f:
            f.write(run("keytool","-exportcert","-rfc",*base,env=env))
        with record.open("x",encoding="utf8") as f:
            f.write(info)
    if record.read_text(encoding="utf8")!=info or run("keytool","-printcert","-file",str(cert))!=run("keytool","-printcert",input=der):
        sys.exit("Backup certificate mismatch.")
    print(info)
    if opts.action!="provision":
        return
    if opts.fingerprint!=fp:
        sys.exit("Supply the confirmed --fingerprint.")
    gh=["gh","secret"]
    names=set(run(*gh,"list","--repo",repo,"--json","name","--jq",".[].name","--limit","1000").decode().split())
    values={"SYNC3D_KEYSTORE_BASE64":base64.b64encode(key.read_bytes()),
            "SYNC3D_KEYSTORE_PASSWORD":password.encode(),"SYNC3D_KEY_PASSWORD":password.encode(),
            "SYNC3D_KEY_ALIAS":alias.encode(),"SYNC3D_UPLOAD_CERT_SHA256":fp.encode()}
    if names.intersection(values):
        sys.exit("Existing signing secrets. Review manually before any change.")
    if input("Sauvegarde vérifiée et dépôt approuvé ? Saisir SYNC3D : ")!="SYNC3D":
        sys.exit("Cancelled.")
    for name,value in values.items():
        run(*gh,"set",name,"--repo",repo,input=value)
        print(name,"saved")
if __name__=="__main__":
    main()
