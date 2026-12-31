(function(){
  var root = document.documentElement;
  if (!root.dataset.torrentialApp) root.dataset.torrentialApp = 'starting';
  var nativeFetch = window.fetch.bind(window);
  window.fetch = function(input, init){
    var url = typeof input === 'string' ? input : (input && input.url) || '';
    var api = url.indexOf('/api/') === 0 || url.indexOf(location.origin + '/api/') === 0;
    if (!api) return nativeFetch(input, init);
    return new Promise(function(resolve, reject){
      function attempt(){
        var state = document.documentElement.dataset.torrentialApp;
        if (state === 'failed') { reject(new Error('Torrential could not start')); return; }
        if (state !== 'ready') { setTimeout(attempt, 100); return; }
        var call;
        try { call = nativeFetch(input, init); } catch (e) { call = Promise.reject(e); }
        call.then(resolve).catch(reject);
      }
      attempt();
    });
  };
  var playing = new Set();
  function report(){
    var active = false;
    playing.forEach(function(video){ if (!video.paused && !video.ended) active = true; });
    var bridge = window.Torrential;
    if (bridge && bridge.setPlaying) bridge.setPlaying(active);
  }
  // A video taken off the page pauses where its events no longer reach the document.
  var watch = 0;
  function check(){
    playing.forEach(function(video){ if (!video.isConnected || video.paused || video.ended) playing.delete(video); });
    if (!playing.size) { clearInterval(watch); watch = 0; report(); }
  }
  function started(event){
    var video = event.target;
    if (!video || video.tagName !== 'VIDEO') return;
    playing.add(video);
    if (!watch) watch = setInterval(check, 1000);
    report();
  }
  function stopped(event){
    var video = event.target;
    if (!video || video.tagName !== 'VIDEO') return;
    playing.delete(video);
    report();
  }
  document.addEventListener('play', started, true);
  document.addEventListener('playing', started, true);
  document.addEventListener('pause', stopped, true);
  document.addEventListener('ended', stopped, true);
  document.addEventListener('emptied', stopped, true);
})();
