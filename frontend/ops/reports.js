import { h, icon, state, api, badge, empty, head, grid, segments, fmt, money, date, shortDate } from './ui.js'

function kpi(label,value,previous,symbol,unit = money) {
  const delta = previous ? Math.round((value / previous - 1)*1000)/10 : 0
  return `<article class="kpi">
    <h3>${icon(symbol)}${label}</h3><strong>${unit(value)}</strong>
    <small>${previous ? badge((delta > 0 ? '+' : '') + fmt(delta) + '%', delta >= 0 ? 'ok' : 'warn') +
      ' so với kỳ trước' : 'Chưa có dữ liệu kỳ trước'}</small></article>`
}

function bars(series) {
  if (!series.length) return empty('Chưa có dữ liệu')
  const max = Math.max(...series.map(v => v.revenue), 1)
  const tick = 10**Math.floor(Math.log10(max))/2
  const upper = Math.ceil(max/tick)*tick
  return `<div class="scroll chart"><div class="bars" style="min-width:${series.length*50}px">
    ${series.map((d,i) => {
      const info = date(d.date) + ' · ' + money(d.revenue)
      return `<div class="bar" tabindex="0" aria-label="${info}">
        <div class="fill" style="height:${d.revenue / upper*100}%"></div>
        <span>${shortDate(d.date)}</span>
        <b class="tip ${i < 2 ? 'start' : i >= series.length-2 ? 'end' : ''}">${money(d.revenue)}</b>
      </div>`
    }).join('')}
    ${[0,.5,1].map(v => `<small style="bottom:${v*100}%">${money(upper*v)}</small>`).join('')}
  </div></div>`
}

export async function dashboard() {
  const days = state.days || 7
  const [data,menu] = await Promise.all([api('/admin/dashboard/revenue?days=' + days),api('/menu')])
  const { series,revenue,orders,previousRevenue,previousOrders,topItems } = data
  const avg = orders ? revenue / orders : 0
  const prevAvg = previousOrders ? previousRevenue / previousOrders : 0
  const popular = topItems.slice(0,5).map(m => {
    const img = menu.find(it => it.name === m.name)?.imageUrl
    return `<div class="rank">${img && /^(https?:\/\/|\/[^/])/.test(img) ?
      `<img class="thumb" referrerpolicy="no-referrer" alt="" src="${h(img)}">` : icon('utensils')}
      <b>${h(m.name)}</b><span>${fmt(m.quantity)} suất</span></div>`
  }).join('')
  return head('Tổng quan',segments('days',{1:'Hôm nay',7:'7 ngày',30:'30 ngày'},days)) +
    `<section class="kpis">
      ${kpi('Doanh thu',revenue,previousRevenue,'wallet')}
      ${kpi('Đơn đã thanh toán',orders,previousOrders,'receipt-text',fmt)}
      ${kpi('Giá trị trung bình đơn',avg,prevAvg,'chart-no-axes-column')}
    </section>
    <div class="overview">
      <section><h2>Doanh thu theo ngày</h2>${bars(series)}</section>
      <section><h2>Món bán chạy</h2>${popular || empty('Chưa có món bán')}</section>
    </div>
    <h2>Chi tiết theo ngày</h2>
    ${grid(['Ngày','Đơn đã thanh toán','Trung bình đơn','Doanh thu'],[...series].reverse().map(d =>
      [date(d.date),fmt(d.orders),money(d.orders ? d.revenue/d.orders : 0),`<b>${money(d.revenue)}</b>`]))}`
}

export async function forecast() {
  const [{ forecast,modelVersion,metrics,recommendations },menu,stock] = await Promise.all([
    api('/admin/forecast'),api('/menu'),api('/inventory')
  ])
  const demand = state.demand || 'items'
  const dishes = demand === 'items'
  const list = dishes ? menu : stock
  const rows = list.map(r => {
    const values = forecast.map(d => d[demand]?.[r.id] ?? 0)
    return [h(r.name),dishes ? 'suất' : h(r.unit),...values.map(fmt),`<b>${fmt(values.reduce((n,v) => n + v,0))}</b>`]
  })
  return head('Báo cáo AI',badge(modelVersion)) +
    `<div class="spread report-head"><h2>Doanh thu dự báo</h2>
      <div class="row">${metrics?.mape == null ? badge('Chưa đủ dữ liệu đánh giá') :
        badge('MAPE ' + fmt(metrics.mape) + '%') + badge('RMSE ' + money(metrics.rmse))}</div></div>
    ${grid(['Ngày','Dự báo','Cận dưới','Cận trên'],forecast.map(d =>
      [date(d.date),`<b>${money(d.revenue)}</b>`,money(d.lower),money(d.upper)]))}
    <div class="spread report-head"><h2>Nhu cầu dự báo</h2>${segments('demand',{items:'Món ăn',ingredients:'Nguyên liệu'},demand)}</div>
    ${grid(['Tên','Đơn vị',...forecast.map(d => shortDate(d.date)),'Tổng'],rows)}
    <h2 class="report-head">Gợi ý món ăn</h2>
    ${grid(['Món','Lượt gợi ý','Điểm trung bình'],(recommendations || []).map(r => [h(r.name),fmt(r.count),fmt(r.score)]),'Chưa ghi nhận gợi ý')}`
}
