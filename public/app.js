const $=id=>document.getElementById(id);
const login=$("login"),dashboard=$("dashboard");
async function api(url,body){const r=await fetch(url,{method:body?"POST":"GET",headers:body?{"Content-Type":"application/json"}:{},body:body?JSON.stringify(body):undefined});const d=await r.json();if(!r.ok)throw Error(d.error||"Request failed");return d}
function mode(){return document.querySelector('input[name="mode"]:checked').value}
function showMode(){$("textField").hidden=mode()!=="text";$("audioField").hidden=mode()!=="audio"}
document.querySelectorAll('input[name="mode"]').forEach(x=>x.addEventListener("change",showMode));
async function check(){try{const d=await api("/api/me");login.hidden=d.loggedIn;dashboard.hidden=!d.loggedIn;if(!d.configured)$("loginError").textContent="Admin password is not configured. Set ADMIN_PASSWORD in Render.";if(d.loggedIn)refresh()}catch(e){$("loginError").textContent=e.message}}
$("loginForm").addEventListener("submit",async e=>{e.preventDefault();try{await api("/api/login",{password:$("password").value});$("loginError").textContent="";check()}catch(x){$("loginError").textContent=x.message}});
$("logout").onclick=async()=>{await api("/api/logout",{});check()};
$("start").onclick=async()=>{try{const d=await api("/api/calls/start",{numbers:$("numbers").value,mode:mode(),message:$("message").value,audioUrl:$("audioUrl").value,consent:$("consent").checked});$("notice").textContent="Queue started.";render(d.job)}catch(e){$("notice").textContent=e.message}};
$("stop").onclick=async()=>{try{const d=await api("/api/calls/stop",{});render(d.job)}catch(e){$("notice").textContent=e.message}};
$("refresh").onclick=refresh;
function render(job){if(!job)return;$("status").textContent=job.status;$("processed").textContent=job.index;$("total").textContent=job.numbers.length;$("stop").disabled=job.status!=="running";$("start").disabled=job.status==="running";$("history").innerHTML=job.results.length?job.results.slice().reverse().map(x=>'<div class="item"><span>'+escapeHtml(x.number)+'<small> '+new Date(x.at).toLocaleString()+'</small></span><b class="tag">'+escapeHtml(x.status)+'</b></div>').join(""):'<p class="empty">No calls yet.</p>';if(job.error)$("notice").textContent=job.error}
function escapeHtml(s){return String(s).replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]))}
async function refresh(){try{const d=await api("/api/status");if(d.job)render(d.job)}catch(e){}}
setInterval(refresh,3000);check();showMode();
