import math
ICON={'YouTube':('#FF3B3B','▶'),'Discord':('#5865F2','D'),'Chrome':('#2B8CF0','C'),'Messages':('#34C77B','M'),'Spotify':('#1DB954','S'),'VEXcode':('#E0444E','V'),'Instagram':('#D6407D','I')}
def ic(n,s=36): c,t=ICON[n]; return f'<div class="ic" style="background:{c};width:{s}px;height:{s}px;border-radius:{int(s*.3)}px;font-size:{int(s*.4)}px">{t}</div>'
SB='<div class="sb"><span>2:36</span><div class="cam"></div><span>▲ ◼ 82%</span></div>'
P={'today':'<circle cx="12" cy="12" r="8" fill="none" stroke="currentColor" stroke-width="2.2"/><path d="M12 8v4l3 2" stroke="currentColor" stroke-width="2.2" fill="none" stroke-linecap="round"/>',
'trends':'<path d="M4 19V11M10 19V5M16 19v-6M22 19H2" stroke="currentColor" stroke-width="2.2" fill="none" stroke-linecap="round"/>',
'insights':'<path d="M12 3a6 6 0 0 0-3.5 10.9V17h7v-3.1A6 6 0 0 0 12 3zM9.5 20h5" stroke="currentColor" stroke-width="2" fill="none" stroke-linecap="round"/>',
'limits':'<path d="M12 3l7 3v5c0 5-3 8-7 10-4-2-7-5-7-10V6z" stroke="currentColor" stroke-width="2" fill="none" stroke-linejoin="round"/>'}
def nav(on):
    s=''
    for k,l in [('today','Today'),('trends','Trends'),('insights','Insights'),('limits','Limits')]:
        s+=f'<div class="{"on" if k==on else ""}"><b><svg viewBox="0 0 24 24">{P[k]}</svg></b>{l}</div>'
    return f'<div class="nav">{s}</div>'
def phone(cap,body,navk=None):
    return f'<div class="col"><div class="phone">{SB}<div class="body">{body}</div>{nav(navk) if navk else ""}<div class="gesture"></div></div><div class="cap">{cap}</div></div>'
def ring(segs,r=78,w=16,size=200,center=''):
    C=2*math.pi*r; off=0; out=f'<circle cx="{size/2}" cy="{size/2}" r="{r}" fill="none" stroke="#1d2230" stroke-width="{w}"/>'
    for frac,col in segs:
        L=C*frac-5
        out+=f'<circle cx="{size/2}" cy="{size/2}" r="{r}" fill="none" stroke="{col}" stroke-width="{w}" stroke-linecap="round" stroke-dasharray="{L} {C}" stroke-dashoffset="{-off}" transform="rotate(-90 {size/2} {size/2})"/>'
        off+=C*frac
    return f'<div style="position:relative;width:{size}px;height:{size}px"><svg width="{size}" height="{size}">{out}</svg><div style="position:absolute;inset:0;display:flex;flex-direction:column;align-items:center;justify-content:center">{center}</div></div>'
def applist(items):
    s=''
    for n,t,f,c in items:
        s+=f'<div class="row" style="padding:7px 0">{ic(n)}<div class="sp"><div class="row"><b style="font-size:14px;font-weight:600">{n}</b><span class="sp"></span><span style="font-size:13px;font-weight:600">{t}</span></div><div class="bar" style="margin-top:7px"><i style="width:{f}%;background:{c}"></i></div></div></div>'
    return s
def page(name,title,sub,phones):
    open(name+'.html','w').write(f'<html><head><link rel="stylesheet" href="ebb.css"></head><body><div class="frame"><div class="title"><h1><span>Ebb</span> · {title}</h1><p>{sub}</p></div>{"".join(phones)}</div></body></html>')
TEAL,IND,CORAL,AMB='#5FE3C0','#7C8CFF','#FF8C6B','#F5C26B'

# ---------- TODAY
today=f'''<div class="hdr"><div><div class="sub">Saturday, Dec 19</div><h2>Today</h2></div><div class="av">D</div></div>
<div class="card" style="display:flex;flex-direction:column;align-items:center;padding:14px 16px 14px">
{ring([(.38,CORAL),(.24,IND),(.16,TEAL),(.1,AMB)],size=170,r=66,w=14,center='<div class="big" style="font-size:34px">3h 12m</div><div class="muted small">screen time</div>')}
<div class="row" style="gap:14px;margin-top:12px;font-size:11px;color:#9aa3b8"><span><b style="color:{CORAL}">●</b> Video</span><span><b style="color:{IND}">●</b> Social</span><span><b style="color:{TEAL}">●</b> School</span><span><b style="color:{AMB}">●</b> Music</span></div>
<div class="chip" style="margin-top:12px">↓ 28 min under your average</div></div>
<div class="row" style="gap:10px"><div class="stat"><div class="v">46</div><div class="l">Pickups</div></div><div class="stat"><div class="v">7:12</div><div class="l">First pickup</div></div><div class="stat"><div class="v">112</div><div class="l">Notifications</div></div></div>
<div class="card" style="background:linear-gradient(135deg,#1b2233,#161a26);border-color:#283049"><div class="row"><span class="chip ind">✦ Suggestion</span><span class="sp"></span><span class="muted small">1 of 3</span></div>
<div style="font-size:15px;font-weight:650;margin-top:10px;line-height:1.35">YouTube sessions are running 38 min on average.</div>
<div class="row" style="margin-top:12px;gap:8px"><span class="btn">Nudge me at 20 min</span><span class="btn ghost">Not now</span></div></div>
<div class="sec">Top apps<a>See all</a></div>
<div class="card" style="padding:8px 14px">{applist([('YouTube','1h 24m',90,CORAL),('Discord','46m',50,IND),('VEXcode','31m',34,TEAL)])}</div>'''

# ---------- TRENDS
days=[('M',3.1),('T',2.2),('W',4.0),('T',2.4),('F',3.6),('S',4.4),('S',3.2)]
bars=''.join(f'<div style="display:flex;flex-direction:column;align-items:center;gap:8px;flex:1"><div style="width:26px;height:{h*30}px;border-radius:9px;background:{"linear-gradient(180deg,#5FE3C0,#2f9c86)" if i==6 else "#2a3246"}"></div><span class="muted small" style="font-weight:{700 if i==6 else 500};color:{"#E9ECF5" if i==6 else ""}">{d}</span></div>' for i,(d,h) in enumerate(days))
heat=''
import random; random.seed(4)
for r in range(4):
    heat+='<div class="row" style="gap:4px">'
    for c in range(12):
        v=[.1,.05,.05,.1,.2,.25,.3,.35,.4,.55,.9,.7][c]*random.uniform(.6,1.1)
        heat+=f'<div style="flex:1;height:18px;border-radius:5px;background:rgba(95,227,192,{min(v,1):.2f})"></div>'
    heat+='</div>'
trends=f'''<div class="hdr"><div><div class="sub">Dec 13 – 19</div><h2>Trends</h2></div></div>
<div class="row" style="background:#141822;border-radius:999px;padding:4px;border:1px solid #1e2330"><div style="flex:1;text-align:center;padding:8px;border-radius:999px;background:#232a3a;font-size:13px;font-weight:650">Week</div><div style="flex:1;text-align:center;padding:8px;font-size:13px;color:#7f879b;font-weight:600">Month</div><div style="flex:1;text-align:center;padding:8px;font-size:13px;color:#7f879b;font-weight:600">Year</div></div>
<div class="card"><div class="row" style="align-items:flex-end"><div><div class="muted small">Daily average</div><div style="font-size:28px;font-weight:750;letter-spacing:-1px">3h 16m</div></div><span class="sp"></span><span class="chip warn">↑ 12% vs last week</span></div>
<div style="position:relative;margin-top:14px"><div style="position:absolute;left:0;right:0;bottom:{3.27*30+26}px;border-top:1.5px dashed #4a5370"></div><div class="row" style="align-items:flex-end;height:160px">{bars}</div></div></div>
<div class="card"><div class="sec" style="padding:0 0 10px">By category</div>
<div class="row" style="height:12px;gap:3px;border-radius:6px;overflow:hidden"><i style="flex:38;height:100%;background:{CORAL}"></i><i style="flex:24;height:100%;background:{IND}"></i><i style="flex:16;height:100%;background:{TEAL}"></i><i style="flex:10;height:100%;background:{AMB}"></i><i style="flex:12;height:100%;background:#3a4256"></i></div>
<div style="display:grid;grid-template-columns:1fr 1fr;gap:8px 14px;margin-top:12px;font-size:12px"><span><b style="color:{CORAL}">●</b> Video  <b>1h 14m</b></span><span><b style="color:{IND}">●</b> Social  <b>47m</b></span><span><b style="color:{TEAL}">●</b> School  <b>31m</b></span><span><b style="color:{AMB}">●</b> Music  <b>20m</b></span></div></div>
<div class="card"><div class="row"><div class="sec" style="padding:0">When you use it</div><span class="sp"></span><span class="chip">Peak 9–10 pm</span></div><div style="display:flex;flex-direction:column;gap:4px;margin-top:12px">{heat}</div><div class="row muted" style="font-size:10px;margin-top:6px;justify-content:space-between"><span>8a</span><span>12p</span><span>4p</span><span>8p</span><span>12a</span></div></div>'''

# ---------- INSIGHTS
def ins(tag,cls,t,d,b1,b2='Dismiss'):
    return f'<div class="card"><span class="chip {cls}">{tag}</span><div style="font-size:15px;font-weight:650;margin-top:10px;line-height:1.35">{t}</div><div class="muted" style="font-size:13px;margin-top:6px;line-height:1.45">{d}</div><div class="row" style="margin-top:12px;gap:8px"><span class="btn">{b1}</span><span class="btn ghost">{b2}</span></div></div>'
insights=f'''<div class="hdr"><div><div class="sub">Based on the last 7 days</div><h2>Insights</h2></div></div>
<div class="card" style="background:linear-gradient(135deg,#123a33,#14231f);border-color:#1f4d43"><div class="row">{ring([(.72,TEAL)],r=22,w=6,size=56,center='<b style="font-size:13px">72</b>')}<div><div style="font-weight:700;font-size:15px">Balance score</div><div class="small" style="color:#9fd9c8;margin-top:2px">Up 6 from last week. Chrome down 22%.</div></div></div></div>
{ins('Late nights','warn','52 min a night after 11 pm','Mostly YouTube and Discord. Your first pickup the next day is 40 min later.','Wind down at 10:30')}
{ins('Pickups','ind','You check Discord 31 times a day','Most checks last under a minute and follow a notification.','Bundle notifications')}
{ins('Win','','School apps up 18 min a day','VEXcode time is your highest since you started tracking.','Keep it up','Share')}'''

# ---------- APP DETAIL
wk=[1.1,.8,1.6,.7,1.3,1.9,1.4]
wb=''.join(f'<div style="flex:1;display:flex;flex-direction:column;align-items:center;gap:6px"><div style="width:22px;height:{h*48}px;border-radius:7px;background:{CORAL if i==6 else "#3a2a2a"}"></div><span class="muted" style="font-size:10px">{d}</span></div>' for i,(h,d) in enumerate(zip(wk,'MTWTFSS')))
detail=f'''<div class="row" style="padding:4px 0"><span style="font-size:20px;color:#9aa3b8">←</span><span class="sp"></span><span class="muted" style="font-size:18px">⋮</span></div>
<div class="row" style="gap:14px">{ic('YouTube',56)}<div><div style="font-size:24px;font-weight:700;letter-spacing:-.5px">YouTube</div><div class="muted small">Video · Opened 14 times today</div></div></div>
<div class="card"><div class="row" style="align-items:flex-end"><div><div class="muted small">Today</div><div class="big" style="font-size:34px">1h 24m</div></div><span class="sp"></span><span class="chip warn">↑ 19 min</span></div><div class="row" style="align-items:flex-end;height:110px;margin-top:10px">{wb}</div></div>
<div class="row" style="gap:10px"><div class="stat"><div class="v">38m</div><div class="l">Avg session</div></div><div class="stat"><div class="v">1h 02m</div><div class="l">Longest</div></div><div class="stat"><div class="v">14</div><div class="l">Notifications</div></div></div>
<div class="sec">Controls</div>
<div class="card" style="padding:14px 16px"><div class="row"><div class="sp"><div style="font-weight:650;font-size:14px">Daily limit</div><div class="muted small">Pauses the app when time's up</div></div><div class="tog"></div></div>
<div style="margin-top:14px;position:relative;height:6px;border-radius:3px;background:#232a3a"><i style="position:absolute;left:0;top:0;bottom:0;width:40%;background:{TEAL};border-radius:3px"></i><i style="position:absolute;left:calc(40% - 10px);top:-7px;width:20px;height:20px;border-radius:50%;background:#E9ECF5;box-shadow:0 2px 8px rgba(0,0,0,.5)"></i></div><div class="row small muted" style="margin-top:10px"><span>15m</span><span class="sp"></span><b style="color:#E9ECF5">1h 00m</b><span class="sp"></span><span>3h</span></div></div>
<div class="card" style="padding:14px 16px"><div class="row"><div class="sp"><div style="font-weight:650;font-size:14px">Session nudge</div><div class="muted small">Gentle reminder after 20 min</div></div><div class="tog"></div></div></div>'''

# ---------- LIMITS
def lim(n,used,cap,f,col):
    return f'<div class="row" style="padding:8px 0">{ic(n)}<div class="sp"><div class="row"><b style="font-size:14px;font-weight:600">{n}</b><span class="sp"></span><span class="small muted"><b style="color:#E9ECF5">{used}</b> / {cap}</span></div><div class="bar" style="margin-top:7px"><i style="width:{f}%;background:{col}"></i></div></div></div>'
limits=f'''<div class="hdr"><div><div class="sub">Stay in charge</div><h2>Limits</h2></div></div>
<div class="card" style="background:linear-gradient(140deg,#262d52,#171b2c);border-color:#323b6a;padding:18px"><div class="row"><div class="sp"><div style="font-size:17px;font-weight:700">Focus session</div><div class="small" style="color:#aab3e6;margin-top:3px">Pauses 6 distracting apps</div></div><div style="font-size:28px">◎</div></div>
<div class="row" style="gap:8px;margin-top:14px"><span class="btn ghost" style="background:#2e3660">25m</span><span class="btn" style="background:#A3AFFF;color:#11163a">45m</span><span class="btn ghost" style="background:#2e3660">90m</span><span class="sp"></span><span class="btn" style="background:#E9ECF5;color:#11163a">Start</span></div></div>
<div class="sec">App timers<a>+ Add</a></div>
<div class="card" style="padding:8px 14px">{lim('YouTube','1h 24m','1h 30m',93,CORAL)}{lim('Discord','46m','1h',76,IND)}{lim('Instagram','12m','30m',40,TEAL)}</div>
<div class="sec">Schedules</div>
<div class="card" style="padding:14px 16px"><div class="row"><div style="font-size:20px">☾</div><div class="sp"><div style="font-weight:650;font-size:14px">Wind down</div><div class="muted small">10:30 pm – 7:00 am · Grayscale</div></div><div class="tog"></div></div></div>
<div class="card" style="padding:14px 16px"><div class="row"><div style="font-size:20px">⚙</div><div class="sp"><div style="font-weight:650;font-size:14px">Robotics</div><div class="muted small">Tue, Thu · 3:00 – 5:00 pm</div></div><div class="tog off"></div></div></div>'''

# ---------- FOCUS ACTIVE
focus=f'''<div style="flex:1;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:22px;margin:-6px -18px 0;background:radial-gradient(70% 50% at 50% 38%,#232a55 0%,#0B0D13 70%)">
<div class="chip ind">● Focus on</div>
{ring([(.62,'#A3AFFF')],r=110,w=10,size=260,center='<div style="font-size:52px;font-weight:300;letter-spacing:-2px">17:04</div><div class="muted small">of 45:00</div>')}
<div style="text-align:center"><div style="font-size:16px;font-weight:650">Autonomous code, block 2</div><div class="muted small" style="margin-top:4px">6 apps paused · Calls still ring</div></div>
<div class="row" style="gap:10px">{''.join(f'<div style="opacity:.35;filter:grayscale(1)">{ic(n,40)}</div>' for n in ['YouTube','Discord','Instagram','Spotify'])}</div>
<div class="row" style="gap:10px;margin-top:8px"><span class="btn ghost" style="padding:12px 22px">+5 min</span><span class="btn" style="background:#E9ECF5;color:#11163a;padding:12px 22px">End early</span></div></div>'''

page('screens-1','Core screens','Dark theme. Bottom nav: Today, Trends, Insights, Limits.',[phone('Today',today,'today'),phone('Trends',trends,'trends'),phone('Insights',insights,'insights')])
page('screens-2','Detail & control','Tap any app to open it; limits and focus run on-device.',[phone('App detail',detail),phone('Limits',limits,'limits'),phone('Focus session',focus)])
