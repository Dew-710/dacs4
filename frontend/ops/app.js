import { $, h, icon, icons, roles, state, session, dialog, actions, api, notify, busy, button, tool, field, filterTable } from './ui.js'
import { tables, orders, kitchen, bookings, requests } from './service.js'
import { dashboard, forecast, menu, inventory, vouchers, accounts, logs, settings, qr } from './admin.js?v=payment-config-20261223'

const pages = {
  dashboard: ['Tổng quan', 'layout-dashboard', dashboard],
  tables: ['Sơ đồ bàn', 'armchair', tables],
  orders: ['Đơn hàng', 'clipboard-list', orders],
  kitchen: ['Màn hình bếp', 'chef-hat', kitchen],
  bookings: ['Đặt bàn', 'calendar-days', bookings],
  requests: ['Yêu cầu khách', 'bell-ring', requests],
  menu: ['Thực đơn', 'utensils', menu],
  inventory: ['Kho nguyên liệu', 'package', inventory],
  forecast: ['Báo cáo AI', 'chart-no-axes-combined', forecast],
  vouchers: ['Khuyến mãi', 'ticket-percent', vouchers],
  accounts: ['Nhân viên', 'users', accounts],
  qr: ['Mã QR bàn', 'qr-code', qr],
  logs: ['Nhật ký', 'scroll-text', logs],
  settings: ['Hệ thống', 'settings', settings]
}
const staff = ['tables', 'orders', 'kitchen', 'bookings', 'requests']
const manager = ['dashboard', ...staff, 'menu', 'inventory', 'forecast', 'vouchers', 'accounts']
const access = { STAFF:staff, KITCHEN:['kitchen'], MANAGER:manager, ADMIN:[...manager, 'qr', 'logs', 'settings'] }
const brand = '<span class="brand"><img src="/assets/brand.svg" alt="">Bếp Mộc</span>'
const app = $('#app')
let stop = null
let revision = 0
let lastPage = ''
let timer
let poll = null

function login() {
  const demo = ['localhost','127.0.0.1','[::1]'].includes(location.hostname)
  app.innerHTML = `<div class="signin">
    <form>
      ${brand}
      <h1>Đăng nhập nhân viên</h1>
      ${field('username','Tên đăng nhập','','text','required autocomplete="username"')}
      <label>Mật khẩu<span class="password"><input name="password" type="password" required autocomplete="current-password">
        ${tool('showPassword','eye','Hiện mật khẩu')}</span></label>
      <p class="form-error" role="alert"></p>
      <button class="btn primary" type="submit">Đăng nhập ${icon('arrow-right')}</button>
      ${demo ? `<section><span>Tài khoản thử nghiệm</span><div class="row">
        ${Object.keys(access).map(role => button('fill', '', roles[role], role)).join('')}
      </div></section>` : ''}
      <a href="/">${icon('arrow-left')} Quay lại thực đơn</a>
    </form>
  </div>`
  icons()
  const form = $('form', app)
  form.onsubmit = event => {
    event.preventDefault()
    busy($('[type=submit]',form), async () => {
      try {
        $('.form-error').textContent = ''
        const user = await api('/auth/login', 'POST', Object.fromEntries(new FormData(form)))
        if (!Object.hasOwn(access, user.role)) throw Error('Tài khoản này không có quyền truy cập khu vực nhân viên.')
        session.user = user
        sessionStorage.setItem('ops-user', JSON.stringify(user))
        shell()
      } catch (error) {
        $('.form-error', form).textContent = error.message
      }
    })
  }
}

actions.fill = (_, btn) => {
  $('[name=username]').value = btn.dataset.id.toLowerCase()
  $('[name=password]').value = 'BepMoc@123'
  $('[type=submit]').focus()
}
actions.showPassword = (_, btn) => {
  const input = $('[name=password]')
  const show = input.type === 'password'
  input.type = show ? 'text' : 'password'
  btn.innerHTML = icon(show ? 'eye-off' : 'eye')
  btn.title = show ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'
  btn.setAttribute('aria-label',btn.title)
  icons()
}
session.logout = actions.logout = () => {
  stop?.()
  clearInterval(poll)
  poll = null
  clearTimeout(timer)
  timer = null
  app.classList.remove('nav-open')
  revision++
  sessionStorage.removeItem('ops-user')
  session.user = null
  dialog.close()
  lastPage = ''
  history.replaceState(null, '', location.pathname)
  login()
}
actions.toggleNav = () => app.classList.toggle('nav-open')
document.addEventListener('keydown', e => {
  if (e.key === 'Escape') app.classList.remove('nav-open')
})

function shell() {
  const { role, fullName, token } = session.user
  const links = access[role].map(key => {
    const label = key === 'accounts' && role === 'ADMIN' ? 'Tài khoản' : pages[key][0]
    return `<a href="#${key}">${icon(pages[key][1])}${label}${key === 'requests' ? '<span id="calls"></span>' : ''}</a>`
  }).join('')
  app.innerHTML = `<div class="scrim" data-action="toggleNav"></div>
    <aside>${brand}
      <nav>${links}</nav>
      <a href="/" class="menu-link">${icon('external-link')}Thực đơn khách</a>
      <div class="profile"><div><b>${h(fullName)}</b><small>${roles[role]}</small></div>${tool('logout','log-out','Đăng xuất')}</div>
    </aside>
    <div class="workspace">
      <header class="top"><div class="row">${tool('toggleNav','menu','Mở điều hướng','','hamburger')}
        <span class="desktop-date">${icon('calendar-days')} ${new Date().toLocaleDateString('vi-VN',{ weekday:'long',day:'2-digit',month:'long',year:'numeric' })}</span>
        <span class="compact-brand">${brand}</span>
      </div><div class="row"><span id="live">Đang kết nối</span>${tool('refresh','refresh-cw','Làm mới')}</div></header>
      <main></main>
    </div>`
  $('nav').onclick = () => app.classList.remove('nav-open')
  icons()
  session.refresh()
  const connected = (online, fallback = false) => {
    if (!$('#live')) return
    $('#live').classList.toggle('online', online)
    $('#live').textContent = online ? 'Trực tuyến' : fallback ? 'Đồng bộ định kỳ' : 'Mất kết nối'
  }
  const refreshSoon = () => {
    if (timer) return
    timer = setTimeout(() => { timer = null; session.refresh(true) }, 60)
  }
  const startPolling = () => {
    clearInterval(poll)
    poll = setInterval(() => session.refresh(true).catch(() => {}), 5000)
    connected(false, true)
  }
  stop = window.subscribeLive?.({
    token, topics: ['/topic/kds/1'],
    onEvent: e => {
      if (e.type === 'ORDER_CREATED') notify('Đơn mới #' + e.orderId)
      refreshSoon()
    },
    onOpen: () => { clearInterval(poll); poll = null; connected(true); refreshSoon() },
    onClose: startPolling
  })
  if (!stop) startPolling()
}

session.refresh = async (live = false) => {
  if (!session.user) return
  const options = access[session.user.role]
  const key = options.find(p => p === location.hash.slice(1)) || options[0]
  const main = $('main')
  if (live && ![...staff, 'dashboard','inventory','logs','settings','menu','qr'].includes(key)) return
  const current = ++revision
  if (lastPage !== key) {
    for (const k in state) delete state[k]
    window.scrollTo(0,0)
    lastPage = key
    document.title = pages[key][0] + ' · Bếp Mộc'
    document.querySelectorAll('nav a').forEach(link => link.classList.toggle('selected', link.hash === '#' + key))
    main.innerHTML = '<p class="empty">Đang tải…</p>'
  }
  main.setAttribute('aria-busy', 'true')
  try {
    const [html, calls] = await Promise.all([
      pages[key][2](),
      $('#calls') && key !== 'requests' ? api('/requests').catch(() => null) : null
    ])
    if (current !== revision) return
    if ($('#calls') && (calls || key === 'requests')) $('#calls').textContent = (calls?.length ?? state.requestCount) || ''
    const scroll = [...main.querySelectorAll('.scroll')].map(el => el.scrollLeft)
    const searchFocus = $('.search input', main)
    const pos = searchFocus && document.activeElement === searchFocus ? searchFocus?.selectionStart : null
    main.innerHTML = html
    icons()
    filterTable()
    if (pos != null) {
      const input = $('.search input', main)
      input?.focus({preventScroll:true})
      input?.setSelectionRange(pos,pos)
    }
    main.querySelectorAll('.scroll').forEach((el,i) => el.scrollLeft = scroll[i] || 0)
  } catch (err) {
    if (current === revision) main.innerHTML = `<div class="empty">${h(err.message)}${button('refresh','refresh-cw','Thử lại')}</div>`
  } finally {
    if (current === revision) main.removeAttribute('aria-busy')
  }
}

window.addEventListener('hashchange', () => { dialog.close(); session.refresh() })
if (session.user && Object.hasOwn(access, session.user.role)) shell()
else login()
