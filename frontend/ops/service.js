import { $, h, icon, icons, state, actions, api, mutate, button, tool, badge, empty, head, grid, segments, field, select, modal, money, date, time } from './ui.js'

const tableNames = { FREE:'Trống', OCCUPIED:'Đang phục vụ', RESERVED:'Đã đặt' }
const tableStyles = { OCCUPIED:'ok', RESERVED:'warn' }
const names = { PENDING:'Chờ chế biến', PREPARING:'Đang nấu', READY:'Sẵn sàng', SERVED:'Đã phục vụ', PAID:'Đã thanh toán' }
const itemStyles = { PENDING:'warn', PREPARING:'cool', READY:'ok' }
const steps = {
  PENDING:['PREPARING','Bắt đầu nấu','flame'],
  PREPARING:['READY','Hoàn thành','check'],
  READY:['SERVED','Đã phục vụ','check-check']
}
const elapsed = d => Math.max(0, Math.floor((Date.now() - new Date(d).valueOf()) / 60000))
const wait = d => `<span class="wait" data-since="${h(d)}">${icon('clock-3')}<span>${elapsed(d)} phút</span></span>`
setInterval(() => {
  document.querySelectorAll('[data-since]').forEach(el => $('span', el).textContent = elapsed(el.dataset.since) + ' phút')
}, 15000)

export async function kitchen() {
  const list = (await api('/orders')).sort((a,b) => new Date(a.createdAt) - new Date(b.createdAt))
  const entries = list.flatMap(order => order.items.map(item => ({ order, item })))
  return head('Màn hình bếp') + `<div class="lanes">${Object.keys(steps).map(stage => {
    const tasks = entries.filter(v => v.item.status === stage)
    return `<section class="lane ${stage}">
      <header><h2>${names[stage]}</h2>${badge(tasks.length, itemStyles[stage])}</header>
      ${tasks.map(({order,item}) => `<article class="ticket">
        <div class="spread"><b>Bàn ${h(order.tableNumber)} · #${order.id}</b>${wait(order.createdAt)}</div>
        <h3><strong>${item.quantity}×</strong> ${h(item.name)}</h3>
        ${item.note ? `<p class="note">${icon('message-square-text')}${h(item.note)}</p>` : ''}
        ${nextButton(order, item)}
      </article>`).join('') || empty('Không có món','utensils')}
    </section>`
  }).join('')}</div>`
}

function nextButton(order, item) {
  const next = steps[item.status]
  if (!next) return ''
  const [status, text, symbol] = next
  return `<button class="btn primary" data-action="advance" data-id="${item.id}" data-order="${order.id}"
    data-version="${item.version}" data-status="${status}">${icon(symbol)}${text}</button>`
}
actions.advance = (id, btn) => {
  const { order, status, version } = btn.dataset
  return mutate(`/orders/${order}/items/${id}/status`, 'PATCH', { status, version:Number(version) })
}

export async function orders() {
  const list = await api('/orders')
  const groups = { all:'Tất cả', pending:'Chờ xác nhận', ready:'Có món sẵn sàng' }
  const filter = state.group ?? 'all'
  const shown = list.filter(o => filter === 'all' || (filter === 'pending' ? !o.confirmed : o.items.some(i => i.status === 'READY')))
  return head('Đơn hàng', segments('group',groups,filter)) + (shown.length ? `<div class="orders">${shown.map(order =>
    `<article class="order">
      <header class="spread"><h3>Bàn ${h(order.tableNumber)} · #${order.id}</h3><small>${time(order.createdAt)}</small></header>
      ${order.items.map(i => `<div class="spread item">
        <div><b>${i.quantity}× ${h(i.name)}</b>${i.note ? `<small>${h(i.note)}</small>` : ''}</div>
        ${i.status === 'READY' ? nextButton(order, i) : badge(names[i.status],itemStyles[i.status])}
      </div>`).join('')}
      <footer class="spread"><b>${money(order.finalAmount)}</b>
        ${order.invoiceNumber ? badge('Đã thu · ' + order.invoiceNumber,'ok') :
          order.confirmed ? button('pay','wallet','Thanh toán',order.id,'primary') :
          button('confirm','check','Xác nhận đơn',order.id,'primary')}</footer>
    </article>`).join('')}</div>` : empty('Chưa có đơn hàng phù hợp','clipboard-list'))
}
actions.confirm = id => mutate(`/orders/${id}/confirm`,'POST',undefined,'Đã xác nhận đơn #' + id)
actions.pay = async id => {
  const order = await api('/orders/' + id)
  const detail = `<p class="spread">Tiền món <b>${money(order.totalAmount)}</b></p>
    ${order.discountAmount ? `<p class="spread">Giảm giá · ${h(order.voucherCode)}<b>−${money(order.discountAmount)}</b></p>` : ''}
    <p class="spread">VAT (${order.vatRate}%) <b>${money(order.vatAmount)}</b></p>
    <h3 class="spread">Tổng cộng <b>${money(order.finalAmount)}</b></h3>`
  if (order.invoiceNumber) return modal('Đã thu · ' + order.invoiceNumber,detail)
  modal('Thanh toán thử nghiệm · #' + id, detail, 'Thanh toán', async () => {
    const result = await api('/payments/create','POST',{orderId:id,method:'DEMO'})
    const url = new URL(result.paymentUrl, location.origin)
    if (url.origin !== location.origin) throw Error('Địa chỉ giao dịch không hợp lệ.')
    const payment = window.open(url, '_blank')
    if (!payment) location.assign(url)
  })
}

export async function tables() {
  const list = await api('/tables')
  const zones = [...new Set(list.map(t => t.zone))]
  const selected = state.status || 'all'
  const filters = { all:'Tất cả ('+list.length+')' }
  for (const [code, name] of Object.entries(tableNames)) filters[code] = name + ' (' + list.filter(t => t.status === code).length + ')'
  return head('Sơ đồ bàn',segments('status',filters,selected)) + (zones.map(zone => {
    const seats = list.filter(t => t.zone === zone && (selected === 'all' || selected === t.status))
    if (!seats.length) return ''
    return `<h2 class="zone">${h(zone)}</h2><div class="tables">${seats.map(t =>
      `<article class="seat ${t.status}">
        <div class="spread">${badge(tableNames[t.status], tableStyles[t.status])}
          ${t.status === 'OCCUPIED' ? tool('closeTable','door-open','Kết thúc phiên',t.id) : ''}
        </div>
        <h3>${icon('armchair')}Bàn ${h(t.tableNumber)}</h3><small>${t.capacity} chỗ</small>
        ${t.status === 'OCCUPIED' ? button('addOrder','plus','Gọi món',t.id,'primary') :
          t.status === 'FREE' ? button('openTable','door-open','Mở bàn',t.id) :
          '<a class="btn secondary" href="#bookings">Xem đặt bàn</a>'}
      </article>`).join('')}</div>`
  }).join('') || empty('Không có bàn phù hợp','armchair'))
}

actions.openTable = id => mutate(`/tables/${id}/open`,'POST',undefined,'Đã mở bàn')
actions.closeTable = (id,btn) => modal('Kết thúc phiên', `<p>Đóng phiên phục vụ tại ${h($('h3',btn.closest('article')).textContent)}?</p>`,
  'Đóng bàn', () => mutate(`/tables/${id}/close`,'POST',undefined,'Đã đóng bàn'))

actions.addOrder = async (tableId, btn) => {
  const table = $('h3',btn.closest('article')).textContent
  const menu = (await api('/menu')).filter(m => m.status === 'AVAILABLE' && m.stockQuantity > 0)
  if (!menu.length) return modal(table, empty('Thực đơn tạm hết món'))
  const choices = Object.fromEntries(menu.map(m => [m.id,m.name + ' · ' + money(m.price)]))
  const form = modal('Gọi món · ' + table, `<div class="cart"></div>${button('line','plus','Thêm món')}
    ${field('voucherCode','Mã khuyến mãi (tùy chọn)','','text','maxlength="32"')}
    <p class="spread">Tạm tính <b id="subtotal"></b></p>`, 'Gửi đến bếp', async ({voucherCode}) => {
    const items = [...form.querySelectorAll('.line')].map(line => ({
      menuItemId: +$('select',line).value, quantity: +$('[type=number]',line).value, note: $('[type=text]',line).value
    }))
    if (!items.length) throw Error('Vui lòng chọn món.')
    await mutate('/orders','POST',{tableId,items,voucherCode},'Đã gửi đơn đến bếp')
  })
  const total = () => {
    let sum = 0
    for (const el of form.querySelectorAll('.line')) {
      const m = menu.find(v => v.id === +$('select',el).value)
      const count = $('[type=number]',el)
      count.max = Math.min(50,m.stockQuantity)
      sum += m.price * +count.value
    }
    $('#subtotal').textContent = money(sum)
  }
  actions.line = () => {
    $('.cart').insertAdjacentHTML('beforeend',`<div class="line">
      ${select('menuItemId','Món ăn',choices)}
      <div class="pair">${field('quantity','Số suất',1,'number','required min="1"')}
        ${field('note','Ghi chú','','text','maxlength="250"')}
        ${tool('removeLine','trash-2','Bỏ món','','danger')}
      </div></div>`)
    icons()
    total()
  }
  actions.removeLine = (_,btn) => { btn.closest('.line').remove(); total() }
  form.oninput = total
  actions.line()
}

export async function bookings() {
  const [list,seats] = await Promise.all([api('/bookings'),api('/tables')])
  const labels = { BOOKED:'Sắp đến', SEATED:'Đã nhận bàn', CANCELLED:'Đã hủy' }
  const filter = state.group ?? 'BOOKED'
  const rows = list.filter(b => filter === 'all' || b.status === filter).map(b => [
    `<b>${time(b.bookingTime)}</b> <small>${date(b.bookingTime)}</small>`,
    h(seats.find(t => t.id === b.tableId)?.tableNumber), `<b>${h(b.customerName)}</b><small>${h(b.phone)}</small>`,
    b.partySize, badge(labels[b.status], b.status === 'BOOKED' ? 'warn' : b.status === 'SEATED' ? 'ok' : ''),
    b.status === 'BOOKED' ? button('seat','check','Nhận bàn',b.id) + tool('cancelBooking','x','Hủy đặt bàn',b.id,'danger') : ''
  ])
  return head('Đặt bàn',segments('group',{BOOKED:'Sắp đến',all:'Tất cả'},filter) + button('book','plus','Đặt bàn','','primary'))
    + grid(['Thời gian','Bàn','Khách hàng','Số khách','Trạng thái',''],rows,'Không có lịch đặt bàn')
}
actions.book = async () => {
  const seats = (await api('/tables')).filter(t => t.status === 'FREE')
  if (!seats.length) return modal('Đặt bàn',empty('Hiện không có bàn trống'))
  const local = new Date()
  const min = new Date(local.getTime() - local.getTimezoneOffset() * 60000).toISOString().slice(0,16)
  modal('Đặt bàn', select('tableId','Bàn',Object.fromEntries(seats.map(t => [t.id,`Bàn ${t.tableNumber} · ${t.zone} · ${t.capacity} chỗ`])))
    + field('customerName','Tên khách') + field('phone','Số điện thoại','','tel','required maxlength="18"')
    + field('partySize','Số khách',2,'number','required min="1"')
    + field('bookingTime','Thời gian đến','','datetime-local',`required min="${min}"`), 'Đặt bàn', data => {
    data.tableId = Number(data.tableId)
    if (seats.find(t => t.id === data.tableId).capacity < data.partySize) throw Error('Bàn không đủ chỗ cho số khách đã nhập.')
    return mutate('/bookings','POST',data,'Đã đặt bàn')
  })
}
actions.seat = id => mutate(`/bookings/${id}`,'PATCH',{status:'SEATED'},'Khách đã nhận bàn')
actions.cancelBooking = id => modal('Hủy đặt bàn',`<p>Hủy lịch đặt bàn #${id}?</p>`,'Hủy lịch',
  () => mutate(`/bookings/${id}`,'PATCH',{status:'CANCELLED'},'Đã hủy lịch'),true)

export async function requests() {
  const list = await api('/requests')
  state.requestCount = list.length
  return head('Yêu cầu khách') + grid(['Bàn','Thời gian chờ','Yêu cầu',''], list.map(r =>
    [`<b>${h(r.tableNumber)}</b>`,wait(r.createdAt),h(r.note), button('resolve','check','Đã xử lý',r.id,'primary')]),
  'Không còn yêu cầu đang chờ')
}
actions.resolve = id => mutate(`/requests/${id}/resolve`,'POST',undefined,'Đã xử lý yêu cầu')
