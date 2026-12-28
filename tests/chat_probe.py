"""Loopback protocol fixture, only for an empty Vivy emulator with synthetic tasks."""
import sys, json, ssl
from pathlib import Path
sys.path.insert(0, str(Path(sys.argv[1]) / 'bench/device'))
import steer_provider as wire

steps = [
    ('resource', dict(name='workflow')),
    ('discover', dict(prefix='application/skills')),
    ('profile', dict(locale='ar-EG')),
    ('review', dict(source='Items %1$d', candidate='Articles %1$s', term='Articles')),
    ('review', dict(source='Items %1$d', candidate='Articles %1$d', term='Articles')),
    ('measure', dict(locale='de-DE', text='Kontoeinstellungen bearbeiten', width=110,size=18,scale=1.8,lines=1)),
    ('measure', dict(locale='ar-EG', text='فتح 12', width=260,size=16,scale=1,lines=2))
]

def decide(req):
    messages=req['messages']
    users=[i for i,m in enumerate(messages) if m['role']=='user']
    if not users or 'localization' not in str(messages[users[-1]]['content']).lower():
        return 'Localization fixture only',False
    trace=[m['content'] for m in messages[users[-1]:] if m['role']=='tool']
    if not trace:
        return ('core_info',{'member':'localization','refresh':True}),False
    n=len(trace)-1
    try:
        r=json.loads(trace[-1])
        if n==0:
            member=r['members'][0]
            assert member['available'] and member['id']=='localization'
            assert {'discover','review','measure','profile'} <= set(member['operations'])
            print('contract',member['version'],flush=True)
        elif n==1:
            assert r['total']==4
            print('workflow',r['total'],flush=True)
        else:
            assert r['ok']
            data=r['data']
            if n==2:
                assert any(a['kind']=='skill' for a in data['rows'])
                print('discover',data['total'],flush=True)
            else:
                print(steps[n-1][0],data,flush=True)
                if n==3: assert data['rtl'] and 'other' in data['quantities']
                elif n==4: assert 'placeholders' in data['issues']
                elif n==5: assert not data['issues']
                elif n==6: assert data['overflow']
                elif n==7: assert not data['overflow']
    except (AssertionError,ValueError,KeyError,IndexError,TypeError):
        print('failed step',n,str(trace[-1])[:210],flush=True)
        return 'Check failed at step '+str(n),False
    if n==len(steps):
        return 'Localization QA passed. The long label wrapped. The RTL sample fit.',False
    action,args=steps[n]
    return ('skill_call',dict(namespace='localization',action=action,args=args)),False

wire.decide=decide
context=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
context.load_cert_chain(sys.argv[2],sys.argv[3])
with wire.ThreadingHTTPServer(('127.0.0.1',39746),wire.Api) as server:
    server.socket=context.wrap_socket(server.socket,server_side=True)
    server.pause=0
    server.serve_forever()
