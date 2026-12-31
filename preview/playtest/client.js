import { BridgeError } from './protocol.js';
const API = '/api/playtest/v1';

export class PlaytestClient {
  #token;
  async request(path, method = 'GET', value, keepalive = false, diagnostic = false) {
    let response;
    try {
      response = await fetch(API+path, {method,cache:'no-store',keepalive,
        headers:{'X-Playtest-Token':this.#token || '',...(diagnostic ? {'X-Playtest-Role':'DIAGNOSTIC'} : {}),...(value === undefined ? {} : {'Content-Type':'application/json'})},
        body:value === undefined ? undefined : JSON.stringify(value),signal:keepalive ? undefined : AbortSignal.timeout(15000)});
    } catch { throw new BridgeError('PLAYTEST_DISCONNECTED','Playtest transport timed out or disconnected'); }
    const data = await response.json();
    if (!response.ok) throw new BridgeError(data.error?.code || 'HTTP_ERROR',data.error?.message || `HTTP ${response.status}`,data.current);
    return data;
  }
  async connect() {
    const connection = await this.request('/connection');
    this.#token = connection.token;
    return this.request('/capabilities');
  }
  session(id, operation = '', method = 'GET', value, keepalive = false) {
    return this.request(`/sessions/${encodeURIComponent(id)}${operation ? '/'+operation : ''}`,method,value,keepalive);
  }
  recording(id, operation = 'manifest', method = 'GET', value) {
    return this.request(`/recordings/${encodeURIComponent(id)}/${operation}`,method,value,false,true);
  }
}
