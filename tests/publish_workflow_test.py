import yaml,subprocess,sys
w=yaml.safe_load(open('.github/workflows/publish-tested-v0.2.yml'))
on=w[True]; j=w['jobs']['publish']; txt=open('.github/workflows/publish-tested-v0.2.yml').read()
assert on['push']['paths']==['.github/workflows/publish-tested-v0.2.yml'] and on['push']['branches']==['main']
assert 'pull_request' not in on and 'pull_request_target' not in on
assert j['permissions']=={'actions':'read','contents':'write'} and w['permissions']=={'contents':'read'}
assert 'actions/checkout' not in txt and 'gh release create' in txt and '--draft' not in txt and '--prerelease' not in txt
e=j['env']; assert e['TESTED_SHA']=='3d08319c5e6fa58543676ce5484fdef4ac8e40b5' and len(e['ZIP_SHA256'])==64 and len(e['CERT_SHA256'])==64
assert e['TAG']=='v0.2' and j['if']=="github.ref == 'refs/heads/main'"
for s in j['steps']:
    open('/tmp/step.sh','w').write(s['run']); subprocess.check_call(['bash','-n','/tmp/step.sh'])
print('publish workflow ok')
import os,re,tempfile,shutil
assert e['GH_REPO']=='${{ github.repository }}' and '--repo "$REPO"' in txt
assert "head -1" not in txt and "| head" not in txt
def block(name):
    m=re.search(r'# BEGIN %s\n(.*?)# END %s'%(name,name),txt,re.S); return "\n".join(l.strip() for l in m.group(1).splitlines())
WANT=e['CERT_SHA256']
def cert(fx):
    d=tempfile.mkdtemp(); shutil.copy('tests/fixtures/apksigner/'+fx,d+'/certs.txt')
    open(d+'/s.sh','w').write(block('cert-check'))
    r=subprocess.run(['bash','-eo','pipefail',d+'/s.sh'],cwd=d,env=dict(os.environ,CERT_SHA256=WANT),capture_output=True); return r.returncode
assert cert('good.txt')==0, 'real apksigner output accepted'
for bad in ('wrongcert.txt','two.txt','dup.txt'): assert cert(bad)!=0, bad
def probe(first):
    d=tempfile.mkdtemp(); open(d+'/gh','w').write('#!/bin/sh\n'+('echo "%s"; echo; echo body; exit 1\n'%first if first else 'echo "connection error" >&2; exit 1\n')); os.chmod(d+'/gh',0o755)
    open(d+'/s.sh','w').write('REPO=x/y TAG=v0.2\n'+block('release-probe'))
    return subprocess.run(['bash','-eo','pipefail',d+'/s.sh'],env=dict(os.environ,PATH=d+':'+os.environ['PATH']),capture_output=True).returncode
assert probe('HTTP/2.0 404 Not Found')==0
for st in ('HTTP/2.0 200 OK','HTTP/2.0 401 Unauthorized','HTTP/2.0 403 Forbidden','HTTP/2.0 500 x',''): assert probe(st)!=0, st
print('fixture checks ok')
