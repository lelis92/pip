// The page a pairing link opens. The secret sits after the # and so never reaches this server.
export const page = app => `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="robots" content="noindex"><title>Pip</title>
<style>*{box-sizing:border-box;margin:0}body{min-height:100dvh;background:#ffd60a;color:#0d0d10;font:500 18px/1.4 system-ui,sans-serif;padding:28px 24px 32px;display:flex;flex-direction:column;max-width:520px;margin:0 auto}html{background:#ffd60a}
canvas{width:100%;aspect-ratio:36/22;display:block;margin:8px 0 22px}h1{font-size:38px;line-height:1.05;letter-spacing:-.03em;margin-bottom:22px}ol{list-style:none;padding:0;display:grid;gap:10px}
a,button{display:block;width:100%;min-height:60px;padding:16px 20px;border:2px solid #0d0d10;border-radius:8px;font:700 19px/1.3 system-ui,sans-serif;color:#0d0d10;background:none;text-align:left;text-decoration:none;cursor:pointer}a.go{background:#0d0d10;color:#ffd60a}:focus-visible{outline:3px solid #0d0d10;outline-offset:3px}p{margin-top:16px;font-size:16px}</style></head><body>
<canvas id="c" width="720" height="440" aria-hidden="true"></canvas><h1 id="h">Hello. I'm Pip.</h1>
<ol><li id="app"${app ? "" : " hidden"}><a id="get" href="/pip.apk">Get the app first</a></li><li><a id="go" class="go" href="#" hidden>Connect</a></li></ol><p id="n"></p>
<script>
const k=location.hash.slice(1),ok=/^[A-Za-z0-9_-]{43}$/.test(k),android=/Android/i.test(navigator.userAgent),$=i=>document.getElementById(i);
if(ok){$('go').hidden=false;$('go').href='pip://pair/'+k+'?r='+encodeURIComponent(location.origin);$('go').textContent='Connect Pip to my agent';$('h').textContent="Let's get connected.";$('get').textContent="I don't have the app yet";$('n').textContent=android?'This link works once, for 15 minutes.':'Open this link on your Android phone, or scan its code with the camera.'}
else $('n').textContent='To connect, ask your agent for a Pip link.';
const x=$('c').getContext('2d'),still=matchMedia('(prefers-reduced-motion:reduce)').matches;let bl=2,lx=0,tx=0,nx=1;
const sat=v=>Math.max(0,Math.min(1,v)),eye=(X,Y,h)=>{const w=2.4,r=Math.min(1.5,h),dx=Math.abs(X)-w+r,dy=Math.abs(Y)-h+r;return sat(.55-(Math.hypot(Math.max(dx,0),Math.max(dy,0))+Math.min(Math.max(dx,dy),0)-r))};
function f(ms){const t=ms/1000;if(t>nx){nx=t+1.5+Math.random()*2.5;tx=[-4,0,4,0][Math.random()*4|0]}lx+=(tx-lx)*.14;if(t>bl+.17)bl=t+2+Math.random()*3;const b=t>bl?1-Math.sin((t-bl)/.17*Math.PI):1;x.clearRect(0,0,720,440);x.fillStyle='#0d0d10';
for(let j=0;j<22;j++)for(let i=0;i<36;i++){const X=i-17.5-lx,Y=j-10,h=Math.max(.42,3.3*b);let v=Math.max(eye(X+6.6,Y+1.5,h),eye(X-6.6,Y+1.5,h));const u=X/4.4;if(Math.abs(u)<1.2)v=Math.max(v,sat(1.02-Math.abs(Y-6.2-1.5*(.55-u*u)))*sat((1.16-Math.abs(u))*4));v=Math.max(v,.2+.07*Math.sin(i*.42+j*.5-t*1.15));const r=18*v;x.beginPath();x.roundRect(i*20+(20-r)/2,j*20+(20-r)/2,r,r,r*.22);x.fill()}
if(!still)requestAnimationFrame(f)}requestAnimationFrame(f);
</script></body></html>`;
