// The broker only sends JSON event notifications. Reload canonical state on reconnect.
window.subscribeLive = function ({token,sessionToken,topics,onEvent,onOpen,onClose}) {
  let socket, stopped = false, retry, delay = 500;
  function connect() {
    if (stopped) return;
    const ws = socket = new WebSocket((location.protocol === 'https:' ? 'wss://' : 'ws://') + location.host + '/ws', 'v12.stomp');
    ws.onopen = () => {
      const headers = ['CONNECT', 'accept-version:1.2', 'host:' + location.hostname, 'heart-beat:0,0'];
      if(token) headers.push('Authorization:Bearer ' + token);
      if(sessionToken) headers.push('X-Table-Token:' + sessionToken);
      ws.send(headers.join('\n') + '\n\n\0');
    };
    ws.onmessage = ({data}) => {
      for(const part of data.split('\0')) {
        const frame = part.trimStart();
        if (frame.startsWith('CONNECTED')) {
          delay = 500;
          topics.forEach((topic,i) => ws.send('SUBSCRIBE\nid:s' + i + '\ndestination:' + topic + '\n\n\0'));
          onOpen?.();
        } else if (frame.startsWith('MESSAGE')) {
          onEvent?.(JSON.parse(frame.slice(frame.indexOf('\n\n')+2)));
        } else if (frame.startsWith('ERROR')) ws.close();
      }
    };
    ws.onclose = () => {
      if(stopped) return;
      onClose?.();
      retry = setTimeout(connect, delay);
      delay = Math.min(15000,delay*2);
    };
  }
  connect();
  return () => { stopped = true; clearTimeout(retry); socket?.close(); };
};
