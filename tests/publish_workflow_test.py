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
