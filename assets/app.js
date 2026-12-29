const $=id=>document.getElementById(id);
const promptBox=$('prompt'),runBtn=$('runBtn'),stopBtn=$('stopBtn'),steps=$('steps'),result=$('result'),runState=$('runState'),status=$('voiceStatus');
const API='https://biggoj-ai.bsl-video-call.workers.dev';
let controller=null;
function addStep(title,detail=''){const el=document.createElement('div');el.className='step';el.textContent=title;if(detail){const small=document.createElement('small');small.textContent=detail;el.append(small)}steps.append(el)}
function showResult(data){result.replaceChildren();const el=document.createElement('div');el.className='result-content';el.textContent=data.answer||'No output';result.append(el)}
async function health(){try{const r=await fetch(API+'/api/health');const d=await r.json();status.textContent=d.backend_ready?'Cloud AI connected · '+(d.model||'ready'):'Cloudflare connected · Kaggle AI waiting';}catch(e){status.textContent='Cloudflare connection failed';}}
runBtn.addEventListener('click',async()=>{
 const prompt=promptBox.value.trim();if(!prompt){promptBox.focus();return}
 controller=new AbortController();runBtn.disabled=true;stopBtn.disabled=false;runState.textContent='RUNNING';steps.replaceChildren();result.replaceChildren();addStep('Connecting to Biggoj Cloud AI','Sending your task securely through Cloudflare.');
 try{
  const response=await fetch(API+'/api/agent/run/stream',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({prompt}),signal:controller.signal});
  if(!response.ok){let message='Request failed ('+response.status+')';try{const d=await response.json();message=d.error||message}catch{}throw new Error(message)}
  const reader=response.body.getReader(),decoder=new TextDecoder();let buffer='';
  while(true){const {value,done}=await reader.read();if(done)break;buffer+=decoder.decode(value,{stream:true});const chunks=buffer.split('\n\n');buffer=chunks.pop()||'';for(const chunk of chunks){const line=chunk.split('\n').find(x=>x.startsWith('data:'));if(!line)continue;const event=JSON.parse(line.slice(5).trim());if(event.type==='step')addStep(event.title,event.detail);if(event.type==='result')showResult(event.data);if(event.type==='error')throw new Error(event.message||'AI error')}}
  runState.textContent='COMPLETED';
 }catch(e){runState.textContent=e.name==='AbortError'?'STOPPED':'ERROR';addStep('Request failed',e.message);status.textContent=e.message}
 finally{runBtn.disabled=false;stopBtn.disabled=true;controller=null;health()}
});
stopBtn.addEventListener('click',()=>controller?.abort());
promptBox.addEventListener('keydown',e=>{if(e.key==='Enter'&&!e.shiftKey){e.preventDefault();runBtn.click()}});
$('themeBtn')?.addEventListener('click',()=>document.body.classList.toggle('light'));
health();
