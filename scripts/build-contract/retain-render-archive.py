#!/usr/bin/env python3
"""Retain the JVM render PNGs of the tour in unpublished custody only.

Packs every PNG under the render directory plus its sha256 index into one tar, then adds that
archive and a receipt as NEW run-bound assets on the same pinned draft release the custody
inputs come from, after re-checking custody identity. Never publishes, tags, edits, deletes,
retries or overwrites. The receipt states these are renders, not device evidence.
"""
import argparse,hashlib,importlib.util,io,json,os,pathlib,re,tarfile,urllib.parse,urllib.request
_spec=importlib.util.spec_from_file_location('custody_inputs',pathlib.Path(__file__).with_name('custody-inputs.py'))
custody_inputs=importlib.util.module_from_spec(_spec);_spec.loader.exec_module(custody_inputs)

def pack(render_dir):
    root=pathlib.Path.cwd().resolve()
    base=render_dir.resolve()
    if not base.is_relative_to(root) or base.is_symlink():raise ValueError('render dir escapes workspace')
    files=sorted(base.iterdir())
    pngs=[f for f in files if f.suffix=='.png']
    if len(pngs)<20:raise ValueError('too few rendered PNGs: %d'%len(pngs))
    index=base/'index.sha256'
    if not index.is_file():raise ValueError('missing index.sha256')
    methods=base/'capture-methods.txt'
    if not methods.is_file():raise ValueError('missing capture-methods.txt')
    names={f.name for f in pngs}|{'index.sha256','capture-methods.txt'}
    if {f.name for f in files}!=names:raise ValueError('unexpected files in render dir')
    expected=sorted(re.split(r'\s+',l.strip(),maxsplit=1) for l in index.read_text().splitlines())
    for digest,name in expected:
        p=base/name.lstrip('* ')
        if p.is_symlink() or not p.is_file() or hashlib.sha256(p.read_bytes()).hexdigest()!=digest:raise ValueError('index mismatch: '+name)
    if len(expected)!=len(pngs)+1 or 'capture-methods.txt' not in {n.lstrip('* ') for _,n in expected}:raise ValueError('index must cover every PNG and capture-methods.txt')
    buf=io.BytesIO()
    with tarfile.open(fileobj=buf,mode='w') as tar:
        for f in pngs+[methods,index]:
            info=tar.gettarinfo(str(f),arcname=f.name);info.uid=info.gid=0;info.uname=info.gname='';info.mtime=0
            with open(f,'rb') as fh:tar.addfile(info,fh)
    return buf.getvalue(),len(pngs)

def retain(lock,render_dir,receipt_out):
    release,_=custody_inputs.check(lock)
    run=os.environ['GITHUB_RUN_ID'];sha=os.environ['GITHUB_SHA']
    if not run.isdigit() or not re.fullmatch('[0-9a-f]{40}',sha):raise ValueError('invalid run/source binding')
    existing={a['name'] for a in release['assets']}
    data,count=pack(render_dir)
    name='Seali-tour-render-'+run+'.tar'
    rname='Seali-tour-render-'+run+'-receipt.json'
    if name in existing or rname in existing:raise ValueError('output asset already exists; do not overwrite')
    digest=hashlib.sha256(data).hexdigest()
    receipt={'source_sha':sha,'run_id':run,'custody_release_id':release['id'],'kind':'jvm-render-not-device',
             'png_count':count,'archive':{'name':name,'sha256':digest,'bytes':len(data)},
             'runtime_tested':False,'device_tested':False,'public_release_ready':False}
    items=[(name,data),(rname,(json.dumps(receipt,indent=2)+'\n').encode())]
    results=[]
    for n,d in items:
        custody_inputs.check(lock)
        url='https://uploads.github.com/repos/'+custody_inputs.REPO+'/releases/'+str(release['id'])+'/assets?name='+urllib.parse.quote(n,safe='')
        request=urllib.request.Request(url,data=d,method='POST',headers={'Authorization':'Bearer '+os.environ['GH_TOKEN'],'Content-Type':'application/octet-stream','X-GitHub-Api-Version':'2022-11-28'})
        with urllib.request.build_opener(custody_inputs.NoRedirect).open(request,timeout=120) as response:a=json.load(response)
        h=hashlib.sha256(d).hexdigest()
        if a['name']!=n or a['size']!=len(d) or a.get('digest')!='sha256:'+h:raise ValueError('retained asset identity mismatch')
        results.append({'id':a['id'],'name':n,'sha256':h,'bytes':len(d)})
    custody_inputs.check(lock)
    receipt_out.write_text(json.dumps({'retained':results,'unpublished':True},indent=2)+'\n')
    return results

if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--render-dir',type=pathlib.Path,required=True);p.add_argument('--receipt-out',type=pathlib.Path,required=True);a=p.parse_args()
    lock=json.loads(pathlib.Path(__file__).with_name('alpha7-input-lock.json').read_text())
    retain(lock,a.render_dir,a.receipt_out)
    print(json.dumps({'retained':2,'unpublished':True}))
