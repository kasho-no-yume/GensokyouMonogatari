const requested = new URLSearchParams(location.search).get('mode');
const mode = ['playtest','replay'].includes(requested) ? requested : 'static';
document.body.dataset.mode = mode;
import(mode === 'playtest' ? './playtest/app.js' : mode === 'replay' ? './playtest/replay.js' : './static-app.js').catch(error => {
  const panel = document.getElementById('error');
  panel.style.display = 'block'; panel.textContent = error.message;
  console.error(error);
});
