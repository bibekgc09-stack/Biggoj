(() => {
 const $=id=>document.getElementById(id);
 const drawer=$('drawer'),searchWrap=$('searchWrap'),welcome=$('welcome'),prompt=$('prompt');
 const toggleDrawer=show=>{drawer.hidden=!show};
 $('menuBtn')?.addEventListener('click',()=>toggleDrawer(drawer.hidden));
 $('closeDrawer')?.addEventListener('click',()=>toggleDrawer(false));
 $('drawerNew')?.addEventListener('click',()=>{prompt.value='';prompt.focus();$('steps').replaceChildren();$('result').replaceChildren();welcome.hidden=false;toggleDrawer(false)});
 $('newChatBtn')?.addEventListener('click',()=>{prompt.value='';prompt.focus();$('steps').replaceChildren();$('result').replaceChildren();welcome.hidden=false});
 $('searchBtn')?.addEventListener('click',()=>{searchWrap.hidden=!searchWrap.hidden;if(!searchWrap.hidden)$('chatSearch').focus()});
 $('chatSearch')?.addEventListener('input',e=>{const q=e.target.value.toLowerCase();document.querySelectorAll('#steps .step,#result .result-content').forEach(n=>n.style.display=!q||n.textContent.toLowerCase().includes(q)?'':'none')});
 $('attachBtn')?.addEventListener('click',()=>$('fileInput').click());
 $('fileInput')?.addEventListener('change',e=>{$('attachLabel').textContent=e.target.files?.[0]?.name||''});
 $('dictateBtn')?.addEventListener('click',()=>{
  const SR=window.SpeechRecognition||window.webkitSpeechRecognition;
  if(!SR){$('voiceStatus').textContent='इस browser में voice typing उपलब्ध नहीं है।';return}
  const r=new SR();r.lang='hi-IN';r.interimResults=false;r.onresult=e=>{prompt.value+=(prompt.value?' ':'')+e.results[0][0].transcript;prompt.dispatchEvent(new Event('input'))};r.onerror=e=>$('voiceStatus').textContent='Mic: '+e.error;r.start();$('voiceStatus').textContent='बोलिए…';
 });
 document.querySelectorAll('[data-nav]').forEach(b=>b.addEventListener('click',()=>{
  const tab=b.dataset.nav;
  document.querySelectorAll('.nav-item').forEach(n=>n.classList.toggle('active',n.dataset.nav===tab));
  if(tab==='chat'){prompt.focus();toggleDrawer(false)}
  else if(tab==='activity'){toggleDrawer(true);$('steps').scrollIntoView({behavior:'smooth',block:'start'})}
  else if(tab==='tools'){toggleDrawer(true)}
  else if(tab==='settings'){document.body.classList.toggle('light')}
 }));
 const observer=new MutationObserver(()=>{if($('steps').children.length||$('result').children.length)welcome.hidden=true});
 observer.observe($('steps'),{childList:true,subtree:true});observer.observe($('result'),{childList:true,subtree:true});
 prompt?.addEventListener('input',()=>{prompt.style.height='auto';prompt.style.height=Math.min(prompt.scrollHeight,130)+'px'});
})();