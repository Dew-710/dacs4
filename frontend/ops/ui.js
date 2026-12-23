export const $ = (selector, parent = document) => parent.querySelector(selector)
export const h = value => String(value ?? '').replace(/[&<>"']/g, c => ({
  '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
})[c])
export const fmt = n => Number(n || 0).toLocaleString('vi-VN', { maximumFractionDigits: 3 })
export const money = n => fmt(Math.round(n)) + ' ₫'
export const date = d => new Date(d).toLocaleDateString('vi-VN')
export const shortDate = d => new Date(d).toLocaleDateString('vi-VN', { day: '2-digit', month: '2-digit' })
export const time = d => new Date(d).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' })
export const icon = id => id ? `<i data-lucide="${id}" aria-hidden="true"></i>` : ''
export const icons = () => window.lucide?.createIcons({ attrs: { 'stroke-width': 1.8 } })
export const roles = { STAFF:'Phục vụ', KITCHEN:'Nhân viên bếp', MANAGER:'Quản lý', ADMIN:'Quản trị viên', CUSTOMER:'Khách hàng' }
export const session = { user: JSON.parse(sessionStorage.getItem('ops-user') || 'null') }
export const state = {}
export const dialog = $('#modal')
export const actions = {
  cancel: () => dialog.close(),
  refresh: () => session.refresh()
}

export async function api(path, method = 'GET', data) {
  const token = session.user?.token
  const headers = {}
  if (data !== undefined) headers['Content-Type'] = 'application/json'
  if (token) headers.Authorization = 'Bearer ' + token
  const response = await fetch('/api' + path, { method, headers, body: JSON.stringify(data) })
  if (session.user?.token !== token) throw Error('Phiên làm việc đã thay đổi.')
  if (!response.ok) {
    const error = await response.json().catch(() => null)
    if (response.status === 401 && token && token === session.user?.token) {
      session.logout()
      notify(error?.message || 'Phiên đăng nhập đã hết hạn.', true)
    }
    throw Error(error?.message || 'Không thể thực hiện. Vui lòng thử lại.')
  }
  if (response.headers.get('content-type')?.includes('image/png')) return response.blob()
  const text = await response.text()
  return text ? JSON.parse(text) : null
}

let noticeTimeout
export function notify(text, error = false) {
  const bar = $('#notice')
  bar.textContent = text
  bar.className = error ? 'error' : ''
  bar.hidden = false
  clearTimeout(noticeTimeout)
  noticeTimeout = setTimeout(() => bar.hidden = true, error ? 6000 : 3000)
}

export async function busy(button, fn) {
  if (button.disabled) return
  button.disabled = true
  try {
    await fn()
  } catch (e) {
    if (dialog.open) {
      const target = $('.form-error', dialog)
      target.textContent = e.message
      target.scrollIntoView({ block:'nearest' })
    } else notify(e.message, true)
  } finally {
    button.disabled = false
  }
}

document.addEventListener('click', e => {
  const button = e.target.closest('[data-action]')
  if (!button) return
  const { action, id } = button.dataset
  busy(button, () => actions[action](Number(id), button))
})

export function button(action, symbol, text, id = '', style = 'secondary') {
  return `<button type="button" class="btn ${style}" data-action="${action}" data-id="${id}">${icon(symbol)}${h(text)}</button>`
}
export function tool(action, symbol, title, id = '', style = '') {
  return `<button type="button" class="tool ${style}" data-action="${action}" data-id="${id}"
    aria-label="${h(title)}" title="${h(title)}">${icon(symbol)}</button>`
}
export const badge = (txt, style = '') => `<span class="badge ${style}">${h(txt)}</span>`
export const empty = (txt, symbol = 'inbox') => `<div class="empty">${icon(symbol)} ${h(txt)}</div>`
export const head = (title, controls = '') => `<div class="pagehead"><h1>${h(title)}</h1><div class="row">${controls}</div></div>`
export const search = (label = 'Tìm kiếm') => `<label class="search">${icon('search')}
  <input type="search" aria-label="${h(label)}" placeholder="${h(label)}" value="${h(state.query)}"></label>`

export function grid(headers, rows, message = 'Chưa có dữ liệu') {
  if (!rows.length) return empty(message)
  return `<div class="scroll"><table>
    <thead><tr>${headers.map(t => `<th>${h(t)}</th>`).join('')}</tr></thead>
    <tbody>${rows.map(r => `<tr>${r.map(c => `<td>${c}</td>`).join('')}</tr>`).join('')}</tbody>
    </table></div>`
}

export function segments(group, options, selected) {
  return `<div class="segments">${Object.entries(options).map(([value, label]) =>
    `<button type="button" data-action="segment" data-group="${group}" data-value="${h(value)}"
      aria-pressed="${String(selected) === value}">${h(label)}</button>`).join('')}</div>`
}
actions.segment = (_, btn) => {
  state[btn.dataset.group] = btn.dataset.value
  session.refresh()
}

export function filterTable() {
  const normal = s => s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replaceAll('đ', 'd')
  const input = $('.search input')
  if (!input) return
  const filter = () => {
    state.query = input.value
    const q = normal(input.value.trim())
    const rows = [...document.querySelectorAll('main tbody tr')]
    rows.forEach(row => row.hidden = !normal(row.textContent).includes(q))
    $('#no-match')?.remove()
    if (rows.length && rows.every(r => r.hidden)) {
      $('main').insertAdjacentHTML('beforeend','<div class="empty" id="no-match">Không tìm thấy kết quả.</div>')
    }
  }
  input.oninput = filter
  filter()
}

export const field = (name, label, value = '', type = 'text', attrs = 'required') =>
  `<label>${h(label)}<input name="${name}" type="${type}" value="${h(value)}" ${attrs}></label>`
export const select = (name, label, options, value) =>
  `<label>${h(label)}<select required name="${name}">${Object.entries(options).map(([id, text]) =>
    `<option value="${h(id)}" ${id === String(value) ? 'selected' : ''}>${h(text)}</option>`).join('')}</select></label>`

export function modal(title, content, submit, callback, danger = false) {
  dialog.innerHTML = `<form class="dialog-form">
    <header class="spread"><h2 id="modal-title">${h(title)}</h2>${tool('cancel','x','Đóng')}</header>
    ${content}
    <p class="form-error" role="alert"></p>
    ${submit ? `<footer>${button('cancel','','Hủy')}<button type="submit" class="btn ${danger ? 'red' : 'primary'}">
      ${icon(danger ? 'trash-2' : 'check')}${h(submit)}</button></footer>` : ''}
  </form>`
  icons()
  if (!dialog.open) dialog.showModal()
  const form = $('form', dialog)
  form.onsubmit = e => {
    e.preventDefault()
    if (!callback) return
    busy($('[type=submit]', form), async () => {
      const data = Object.fromEntries(new FormData(form))
      form.querySelectorAll('input[type=number]').forEach(el => data[el.name] = +el.value)
      await callback(data)
      if ($('form', dialog) === form) dialog.close()
      session.refresh()
    })
  }
  return form
}

export async function mutate(path, method, data, success) {
  await api(path, method, data)
  if (success) notify(success)
  if (!dialog.open) session.refresh()
}
