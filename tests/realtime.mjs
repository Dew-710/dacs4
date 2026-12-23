// Run against a disposable demo server. This creates 12 real demo orders.
import assert from 'node:assert/strict'
import { setTimeout as wait } from 'node:timers/promises'
const base = process.env.TEST_SERVER || 'http://127.0.0.1:8080'
async function api(path, body, token) {
  const res = await fetch(base+'/api/'+path, {
    method:body?'POST':'GET',headers:{'Content-Type':'application/json',...(token?{'X-Table-Token':token}:{})},
    body:JSON.stringify(body)
  })
  if (!res.ok) throw Error(path+' '+await res.text())
  return res.json()
}
const {token} = await api('auth/login',{username:'kitchen',password:'BepMoc@123'})
const sessions = await Promise.all(Array.from({length:12},(_,i)=>api('qr/BAN'+String(i+1).padStart(2,'0'))))
const ws = new WebSocket(base.replace('http','ws')+'/ws','v12.stomp')
const received = new Map()
const connected = new Promise((resolve,reject)=>{
  const deadline=setTimeout(()=>reject(Error('STOMP timeout')),5000)
  ws.onopen=()=>ws.send('CONNECT\naccept-version:1.2\nhost:localhost\nAuthorization:Bearer '+token+'\n\n\0')
  ws.onmessage=({data})=>{
    if(data.startsWith('CONNECTED')){
      ws.send('SUBSCRIBE\nid:k\ndestination:/topic/kds/1\n\n\0')
      clearTimeout(deadline)
      resolve()
    }else if(data.startsWith('MESSAGE')){
      const e=JSON.parse(data.split('\n\n')[1].split('\0')[0])
      if(e.type==='ORDER_CREATED') received.set(e.orderId,performance.now())
    }
  }
})
try{
  await connected
  await wait(200)
  const results = await Promise.all(sessions.map(async s=>{
    const start=performance.now()
    const order=await api('orders',{items:[{menuItemId:14,quantity:1,note:'Kiểm thử KDS'}]},s.sessionToken)
    return {id:order.id,start,api:performance.now()-start}
  }))
  await wait(1500)
  assert.equal(new Set(results.map(r=>r.id)).size,12)
  assert(results.every(r=>received.has(r.id)))
  const maxApi=Math.ceil(Math.max(...results.map(r=>r.api)))
  const maxWs=Math.ceil(Math.max(...results.map(r=>received.get(r.id)-r.start)))
  console.log({received:results.length,maxApi,maxWs})
  assert(maxWs<1000 && maxApi<500)
} finally {ws.close()}
