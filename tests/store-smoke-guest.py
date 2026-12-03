import http.client, json, os, pathlib, socket, subprocess, sys, time
from base64 import b64encode
name, port = sys.argv[1], int(sys.argv[2])
paths = {"radicale":"/var/lib/radicale/.initial-password",
         "ntfy":"/var/lib/ntfy/.initial-password",
         "mosquitto":"/var/lib/homedroid-mqtt/.initial-password"}
subprocess.run(["sh","-euc",pathlib.Path("/recipe/install.sh").read_text()],check=True)
initial = pathlib.Path(paths[name]).read_text() if name in paths else None
if initial is not None:
    assert len(initial)==32 and all(c in "0123456789abcdef" for c in initial)
    assert os.stat(paths[name]).st_mode & 0o077 == 0
    # Repeat the real install to catch credentials overwritten by upgrades/retries.
    subprocess.run(["sh","-euc",pathlib.Path("/recipe/install.sh").read_text()],check=True)
    assert pathlib.Path(paths[name]).read_text() == initial
process = subprocess.Popen(json.loads(pathlib.Path("/recipe/run.json").read_text()))
def request_http(method, path, auth=False, body=None):
    conn=http.client.HTTPConnection("127.0.0.1",port,timeout=2)
    headers={}
    if auth: headers["Authorization"]="Basic "+b64encode(("admin:"+initial).encode()).decode()
    if method=="PROPFIND": headers["Depth"]="0"
    try:
        conn.request(method,path,body=body,headers=headers)
        response=conn.getresponse()
        return response.status
    finally: conn.close()
def mqtt(auth=False):
    def field(s):
        b=s.encode();return len(b).to_bytes(2,"big")+b
    payload=field("smoke-ci")
    if auth: payload+=field("admin")+field(initial)
    data=b"\x00\x04MQTT\x04"+(b"\xc2" if auth else b"\x02")+b"\x00\x0a"+payload
    with socket.create_connection(("127.0.0.1",port),timeout=2) as sock:
        sock.sendall(bytes([0x10,len(data)])+data)
        result=sock.makefile("rb").read(4)
        assert len(result)==4 and result[:2]==b"\x20\x02"
        return result[3]
try:
    deadline=time.monotonic()+120
    while True:
        if process.poll() is not None: raise RuntimeError("service exited")
        try:
            if name=="mosquitto": assert mqtt(False) in (4,5);assert mqtt(True)==0
            elif name=="ntfy":
                assert request_http("GET","/v1/health")==200
                assert request_http("POST","/smoke",False,"test") in (401,403)
                assert request_http("POST","/smoke",True,"test") in (200,201)
            elif name=="radicale":
                assert request_http("PROPFIND","/admin/") in (401,403)
                assert request_http("PROPFIND","/admin/",True) in (200,207)
            else: assert request_http("GET","/") in (200,302,303,307,308)
            break
        except (OSError, AssertionError, http.client.HTTPException):
            if time.monotonic()>deadline: raise
            time.sleep(2)
    print(name+": installation, startup and local probe passed",flush=True)
finally:
    process.terminate()
    try: process.wait(timeout=10)
    except subprocess.TimeoutExpired: process.kill(); process.wait()
