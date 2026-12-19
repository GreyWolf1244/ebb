from gen import *
def wiz(step,total,title,expl,content,next_lbl='Next'):
    dots=''.join(f'<i style="flex:1;height:4px;border-radius:2px;background:{TEAL if i<step else "#232a3a"}"></i>' for i in range(total))
    return f'''<div class="row" style="padding:4px 0"><span style="font-size:20px;color:#9aa3b8">✕</span><span class="sp"></span><span class="muted small">YouTube · Lock setup</span><span class="sp"></span><span style="width:20px"></span></div>
<div class="row" style="gap:5px">{dots}</div>
<div><div class="muted small" style="font-weight:600;color:{TEAL}">Step {step} of {total}</div><div style="font-size:24px;font-weight:700;letter-spacing:-.5px;margin-top:4px">{title}</div><div class="muted" style="font-size:13.5px;line-height:1.5;margin-top:8px">{expl}</div></div>
<div style="flex:1;display:flex;flex-direction:column;gap:10px;margin-top:4px">{content}</div>
<div class="row" style="gap:10px;padding:10px 0 26px"><span class="btn ghost" style="padding:14px 22px">Back</span><span class="btn" style="flex:1;padding:14px">{next_lbl}</span></div>'''
def opt(icon,t,d,on=False):
    b='border:1.5px solid #5FE3C0;background:#13251f' if on else ''
    rad=f'<div style="width:20px;height:20px;border-radius:50%;border:2px solid {TEAL if on else "#3a4256"};display:flex;align-items:center;justify-content:center;flex:none">{"<i style=\'width:10px;height:10px;border-radius:50%;background:#5FE3C0\'></i>" if on else ""}</div>'
    return f'<div class="card" style="padding:14px;{b}"><div class="row" style="align-items:flex-start"><div style="font-size:20px;width:26px">{icon}</div><div class="sp"><div style="font-weight:650;font-size:14.5px">{t}</div><div class="muted small" style="margin-top:3px;line-height:1.45">{d}</div></div>{rad}</div></div>'
def slider(label,val,f,lo,hi,hint=''):
    return f'<div class="card" style="padding:14px 16px"><div class="row"><b style="font-size:14px;font-weight:600">{label}</b><span class="sp"></span><b style="color:{TEAL};font-size:14px">{val}</b></div>{f"<div class=\'muted small\' style=\'margin-top:3px\'>{hint}</div>" if hint else ""}<div style="margin-top:14px;position:relative;height:6px;border-radius:3px;background:#232a3a"><i style="position:absolute;left:0;top:0;bottom:0;width:{f}%;background:{TEAL};border-radius:3px"></i><i style="position:absolute;left:calc({f}% - 10px);top:-7px;width:20px;height:20px;border-radius:50%;background:#E9ECF5"></i></div><div class="row muted" style="font-size:11px;margin-top:9px"><span>{lo}</span><span class="sp"></span><span>{hi}</span></div></div>'
def seg(label,opts,on):
    s=''.join(f'<div style="flex:1;text-align:center;padding:8px 4px;border-radius:999px;font-size:12.5px;font-weight:600;{"background:#232a3a;color:#E9ECF5" if i==on else "color:#7f879b"}">{o}</div>' for i,o in enumerate(opts))
    return f'<div class="card" style="padding:14px 16px"><b style="font-size:14px;font-weight:600">{label}</b><div class="row" style="background:#0f121a;border-radius:999px;padding:3px;margin-top:10px;gap:2px">{s}</div></div>'
def tg(t,d,on=True):
    return f'<div class="card" style="padding:13px 16px"><div class="row"><div class="sp"><div style="font-weight:600;font-size:14px">{t}</div><div class="muted small" style="margin-top:2px">{d}</div></div><div class="tog {"" if on else "off"}"></div></div></div>'

s1=wiz(1,4,'How should Ebb stop you?','Pick the style that fits this app. You can mix styles across apps and change it any time.',
 opt('◔','Breather','Short forced break, then you\'re back in and the clock restarts. Good for apps you need but binge.',True)+
 opt('<svg width="20" height="20" viewBox="0 0 24 24"><rect x="6" y="4" width="4" height="16" rx="1.5" fill="#9aa3b8"/><rect x="14" y="4" width="4" height="16" rx="1.5" fill="#9aa3b8"/></svg>','Pause + one more minute','Pauses at your limit. Buy a little extra time, but only as many times as you allow.')+
 opt('■','Hard lock','Closed until your reset time. No buttons, no extensions.'))
s2=wiz(2,4,'Tune the breather','Every session gets a break once it hits the session length. You wait out the break, then the session clock resets.',
 slider('Session length','20 min',30,'5 min','2 h')+slider('Break length','45 sec',22,'5 sec','5 min','Breaks you can\'t skip')+
 seg('During the break show',['Countdown','Breathing','Your usage'],1))
s3=wiz(3,4,'When does it apply?','Choose when this lock is active. Outside these times YouTube is tracked but never paused.',
 seg('Active',['Always','Schedule','Over a limit'],1)+
 '<div class="card" style="padding:14px 16px"><b style="font-size:14px;font-weight:600">Days</b><div class="row" style="gap:6px;margin-top:10px">'+''.join(f'<div style="flex:1;height:36px;border-radius:12px;display:flex;align-items:center;justify-content:center;font-size:13px;font-weight:650;{"background:#5FE3C0;color:#06231b" if on else "background:#1d2230;color:#7f879b"}">{d}</div>' for d,on in zip('SMTWTFS',[0,1,1,1,1,1,0]))+'</div></div>'+
 '<div class="row" style="gap:10px"><div class="stat"><div class="l">From</div><div class="v" style="font-size:18px;margin-top:3px">3:00 pm</div></div><div class="stat"><div class="l">Until</div><div class="v" style="font-size:18px;margin-top:3px">10:30 pm</div></div></div>'+
 tg('Ease in','First week, breaks start at 10 sec and grow',False))
rev=lambda k,v:f'<div class="row" style="padding:11px 0;border-bottom:1px solid #1e2330"><span class="muted" style="font-size:13px">{k}</span><span class="sp"></span><b style="font-size:13.5px;font-weight:600">{v}</b><span class="muted" style="margin-left:10px">›</span></div>'
s4=wiz(4,4,'Look right?','Tap any line to jump back and change it.',
 '<div class="card" style="padding:6px 16px">'+rev('App','YouTube')+rev('Style','Breather')+rev('Session','20 min')+rev('Break','45 sec, breathing')+rev('Active','Weekdays 3–10:30 pm')+'<div class="row" style="padding:11px 0"><span class="muted" style="font-size:13px">Skip a break</span><span class="sp"></span><b style="font-size:13.5px;font-weight:600">Never</b><span class="muted" style="margin-left:10px">›</span></div></div>'+
 f'<div class="card" style="background:#131a2c;border-color:#26304b;padding:13px 16px"><div class="small" style="color:#aab3e6;line-height:1.5">✦ Based on your usage, this would have cut about <b style="color:#E9ECF5">25 min a day</b> last week.</div></div>','Turn on lock')

# lock screens
def lockbg(c): return f'flex:1;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:20px;margin:-6px -18px 0;padding:0 26px;text-align:center;background:radial-gradient(70% 50% at 50% 38%,{c} 0%,#0B0D13 70%)'
breather=f'''<div style="{lockbg('#123a33')}"><div class="row" style="gap:10px">{ic('YouTube',30)}<span class="muted small">Breather · session 3</span></div>
<div style="width:220px;height:220px;border-radius:50%;background:radial-gradient(circle,rgba(95,227,192,.35),rgba(95,227,192,.05) 70%);display:flex;align-items:center;justify-content:center;box-shadow:0 0 0 1px rgba(95,227,192,.25),0 0 60px rgba(95,227,192,.15)"><div><div style="font-size:22px;font-weight:600">Breathe in</div><div class="muted small" style="margin-top:6px">0:31 left</div></div></div>
<div><div style="font-size:18px;font-weight:650">20 minutes in. Quick break.</div><div class="muted" style="font-size:13px;margin-top:6px;line-height:1.5">YouTube opens again when the timer's done. Your session clock resets.</div></div>
<div class="bar" style="width:100%"><i style="width:31%;background:{TEAL}"></i></div><span class="btn ghost" style="padding:12px 22px">Go home</span></div>'''
pause=f'''<div style="{lockbg('#3a2216')}"><div class="row" style="gap:10px">{ic('Discord',30)}<span class="muted small">Daily limit reached</span></div>
<svg width="64" height="64" viewBox="0 0 24 24"><rect x="6" y="4" width="4" height="16" rx="1.5" fill="#F5C26B"/><rect x="14" y="4" width="4" height="16" rx="1.5" fill="#F5C26B"/></svg><div><div style="font-size:22px;font-weight:700">Discord is paused</div><div class="muted" style="font-size:13px;margin-top:6px;line-height:1.5">You've used your 1 hour today. It's back at midnight.</div></div>
<div class="card" style="width:100%;padding:14px"><div class="row"><span class="small muted">Extra minutes left today</span><span class="sp"></span><span class="row" style="gap:5px"><i style="width:10px;height:10px;border-radius:50%;background:{AMB}"></i><i style="width:10px;height:10px;border-radius:50%;background:{AMB}"></i><i style="width:10px;height:10px;border-radius:50%;background:#2a3040"></i></span></div></div>
<span class="btn" style="width:100%;padding:14px;background:{AMB};color:#2b1a05">One more minute · 2 left</span><span class="btn ghost" style="width:100%;padding:14px">Close Discord</span></div>'''
hard=f'''<div style="{lockbg('#2a1530')}"><div class="row" style="gap:10px">{ic('Instagram',30)}<span class="muted small">Hard lock</span></div>
<div style="width:96px;height:96px;border-radius:30px;background:#1d1424;border:1px solid #3a2742;display:flex;align-items:center;justify-content:center;"><svg width="44" height="44" viewBox="0 0 24 24"><rect x="5" y="10" width="14" height="10" rx="3" fill="#D6407D"/><path d="M8 10V7a4 4 0 0 1 8 0v3" stroke="#D6407D" stroke-width="2.2" fill="none"/></svg></div>
<div><div style="font-size:22px;font-weight:700">Instagram is locked</div><div class="muted" style="font-size:13px;margin-top:6px;line-height:1.5">Opens again at</div><div style="font-size:40px;font-weight:300;letter-spacing:-1px;margin-top:4px">7:00 am</div></div>
<div class="card" style="width:100%;padding:14px;text-align:left"><div class="small muted">You set this lock on Dec 19 with no way out. Changes to it take effect tomorrow.</div></div>
<span class="btn ghost" style="width:100%;padding:14px">Go home</span></div>'''

def page2(name,title,sub,phones,w):
    open(name+'.html','w').write(f'<html><head><link rel="stylesheet" href="ebb.css"></head><body><div class="frame" style="width:{w}px"><div class="title"><h1><span>Ebb</span> · {title}</h1><p>{sub}</p></div>{"".join(phones)}</div></body></html>')
page2('screens-3','Step-by-step lock setup','Big settings become short steps: a few choices each, one line of why. Steps slide sideways with a spring.',[phone('1 · Pick a style',s1),phone('2 · Tune it',s2),phone('3 · When',s3),phone('4 · Review',s4)],1830)
page2('screens-4','The three lock styles','What you see when a lock kicks in.',[phone('Breather',breather),phone('Pause + one more minute',pause),phone('Hard lock',hard)],1400)
