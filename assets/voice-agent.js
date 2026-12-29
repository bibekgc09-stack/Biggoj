(() => {
  const prompt = document.getElementById('prompt');
  const run = document.getElementById('runBtn');
  const voiceBtn = document.getElementById('voiceBtn');
  const status = document.getElementById('voiceStatus');
  const result = document.getElementById('result');
  if (!prompt || !run || !voiceBtn || !status) return;
  const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
  let recognition = null, active = false, speaking = false, restartTimer = null;
  const setStatus = text => { status.textContent = text; };
  const speak = text => new Promise(resolve => {
    if (!('speechSynthesis' in window) || !text) return resolve();
    speaking = true;
    try { window.speechSynthesis.cancel(); } catch (_) {}
    const utterance = new SpeechSynthesisUtterance(text.slice(0, 3500));
    utterance.lang = /[\u0900-\u097F]/.test(text) ? 'hi-IN' : 'en-IN';
    utterance.rate = 1.03;
    utterance.onend = utterance.onerror = () => { speaking = false; resolve(); };
    window.speechSynthesis.speak(utterance);
  });
  const startListening = () => {
    if (!active || !recognition || speaking) return;
    try { recognition.start(); setStatus('सुन रहा हूँ… बोलकर coding task बताओ'); }
    catch (_) { setStatus('Mic busy — दोबारा कोशिश कर रहा हूँ'); }
  };
  if (!SpeechRecognition) {
    voiceBtn.disabled = true;
    voiceBtn.textContent = 'Voice not supported here';
    setStatus('इस browser में speech recognition उपलब्ध नहीं है। Chrome में खोलें।');
    return;
  }
  recognition = new SpeechRecognition();
  recognition.lang = 'hi-IN';
  recognition.continuous = true;
  recognition.interimResults = true;
  recognition.maxAlternatives = 1;
  let finalText = '';
  recognition.onresult = event => {
    let interim = '';
    for (let i = event.resultIndex; i < event.results.length; i++) {
      const text = event.results[i][0].transcript.trim();
      if (event.results[i].isFinal) finalText += (finalText ? ' ' : '') + text;
      else interim += text;
    }
    if (interim) setStatus('सुन रहा हूँ: ' + interim.slice(0, 90));
    if (finalText.trim()) {
      const task = finalText.trim(); finalText = '';
      prompt.value = task;
      prompt.dispatchEvent(new Event('input', { bubbles: true }));
      setStatus('Task भेज रहा हूँ: ' + task.slice(0, 90));
      try { recognition.stop(); } catch (_) {}
      run.click();
    }
  };
  recognition.onerror = event => {
    if (event.error === 'not-allowed' || event.error === 'service-not-allowed') {
      active = false; voiceBtn.textContent = '🎙 Start voice work';
      setStatus('Microphone permission दें, फिर दोबारा शुरू करें.');
    } else if (active) setStatus('Voice input: ' + event.error);
  };
  recognition.onend = () => {
    if (active && !speaking) restartTimer = setTimeout(startListening, 700);
  };
  voiceBtn.addEventListener('click', () => {
    active = !active;
    if (active) {
      voiceBtn.textContent = '■ Stop voice work';
      voiceBtn.classList.add('voice-active');
      setStatus('Microphone permission माँगी जा रही है…');
      startListening();
    } else {
      clearTimeout(restartTimer);
      try { recognition.stop(); } catch (_) {}
      try { window.speechSynthesis.cancel(); } catch (_) {}
      speaking = false;
      voiceBtn.textContent = '🎙 Start voice work';
      voiceBtn.classList.remove('voice-active');
      setStatus('Voice mode off');
    }
  });
  const observer = new MutationObserver(() => {
    if (!active || !result.textContent.trim()) return;
    const answer = result.querySelector('.result-content')?.textContent || '';
    if (!answer || result.dataset.spoken === answer) return;
    result.dataset.spoken = answer;
    try { recognition.stop(); } catch (_) {}
    speak(answer).then(() => { if (active) startListening(); });
  });
  observer.observe(result, { childList: true, subtree: true, characterData: true });
})();