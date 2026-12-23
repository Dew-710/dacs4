'use strict';
(() => {
  const $ = selector => document.querySelector(selector);
  const panel = $('#panel');
  const params = new URLSearchParams(location.search);
  const requestedCode = params.get('table');
  const code = requestedCode || 'AUTO';
  const key = 'bm.table.' + code;
  const read = (name, fallback) => JSON.parse(sessionStorage.getItem(name) || 'null') ?? fallback;
  const write = (name, value) => sessionStorage.setItem(name, JSON.stringify(value));
  let user = read('bm.customer', null);
  let sessionToken = read(key, '');
  let cart = read(key + '.cart', []);
  let viewed = read(key + '.viewed', []);
  let qr, menu = [], orders = [], selectedOrder, live = false, stopLive, livePoll, timeout;
  let voucher, category = '', availableOnly = false, sort = 'default', featuredIds = new Set();
  let submitting = false, orderRevision = 0;
  const menuItem = id => menu.find(d => d.id === id);
  const available = dish => dish?.status === 'AVAILABLE' && dish.stockQuantity !== 0;
  const limit = dish => Math.min(50, dish?.stockQuantity ?? 50);
  const used = id => cart.reduce((n, line) => n + (line.menuItemId === id ? line.quantity : 0), 0);
  const money = n => Number(n).toLocaleString('vi-VN') + ' ₫';
  const when = time => new Date(time).toLocaleString('vi-VN', {hour:'2-digit',minute:'2-digit',day:'2-digit',month:'2-digit',year:'numeric'});
  const plain = s => s.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').replaceAll('đ','d').trim();
  const esc = text => String(text ?? '').replace(/[&<>"']/g, ch => '&#' + ch.charCodeAt(0) + ';');
  const icon = name => `<i data-lucide="${name}"></i>`;
  const draw = () => lucide.createIcons();
  const picture = (d, cls='') => `<img ${cls} src="${esc(d?.imageUrl || '/assets/brand.svg')}" alt="">`;
  const tool = (action, name, label, id='', cls='round') =>
    `<button type="button" class="${cls}" data-act="${action}" data-id="${id}" title="${esc(label)}" aria-label="${esc(label)}">${icon(name)}</button>`;
  const textButton = (action, name, label, cls='primary', id='') =>
    `<button type="button" class="${cls}" data-act="${action}" data-id="${id}">${icon(name)}${esc(label)}</button>`;
  const empty = (symbol, message) => `<div class="empty">${icon(symbol)}${esc(message)}${textButton('home','book-open','Xem thực đơn')}</div>`;
  const states = {PENDING:'Chờ xác nhận',CONFIRMED:'Đã xác nhận',PREPARING:'Đang chế biến',READY:'Đã làm xong',SERVED:'Đã phục vụ',PAID:'Đã thanh toán',CANCELLED:'Đã hủy'};
  const state = value => `<span class="status ${['PENDING','PREPARING'].includes(value) ? 'wait' : ''}">${esc(states[value] || value)}</span>`;
  document.addEventListener('error', event => {
    const img = event.target;
    if (img.tagName === 'IMG' && img.getAttribute('src') !== '/assets/brand.svg') img.src = '/assets/brand.svg';
  }, true);

  async function api(path, body) {
    const headers = {};
    if (sessionToken) headers['X-Table-Token'] = sessionToken;
    if (user?.token) headers.Authorization = 'Bearer ' + user.token;
    if (body) headers['Content-Type'] = 'application/json';
    let res;
    try {
      res = await fetch('/api' + path, {method:body ? 'POST' : 'GET', headers, body:body && JSON.stringify(body)});
    } catch {
      throw new Error('Mất kết nối với nhà hàng. Vui lòng thử lại.');
    }
    const data = await res.json().catch(() => null);
    if (!res.ok) throw new Error(data?.message || 'Yêu cầu chưa thành công. Vui lòng thử lại.');
    return data;
  }

  function notice(message) {
    if (panel.open) {
      $('#error').textContent = message;
      $('#error').scrollIntoView({block:'nearest'});
      return;
    }
    clearTimeout(timeout);
    $('#notice').textContent = message;
    $('#notice').hidden = false;
    timeout = setTimeout(() => $('#notice').hidden = true, 2400);
  }

  function openPanel(title, body, view, back='') {
    $('#notice').hidden = true;
    panel.classList.toggle('side', ['cart','orders','order'].includes(view));
    panel.dataset.view = view;
    panel.innerHTML = `<div class="dialog-head">${back ? tool(back,'arrow-left','Quay lại') : ''}
      <h2 id="dialogTitle">${esc(title)}</h2>${tool('close','x','Đóng')}</div>
      ${body}<div id="error" role="alert"></div>`;
    $('#error').className = 'error';
    draw();
    if (!panel.open) panel.showModal();
    panel.scrollTop = 0;
  }

  const categoryIcons = {'':'layout-grid','Khai vị':'salad','Món chính':'utensils','Bún & phở':'soup','Món chay':'leaf','Đồ uống':'glass-water','Tráng miệng':'ice-cream-bowl'};
  function card(d, featured) {
    const ok = available(d);
    const name = `<h3><button data-act="detail" data-id="${d.id}">${esc(d.name)}</button></h3>`;
    const price = `<b>${money(d.price)}</b>`;
    return `<article class="${ok ? '' : 'sold'}" data-dish="${d.id}">
      ${picture(d, featured ? '' : 'loading="lazy"')}
      ${featured ? '' : name + '<p>' + esc(d.description) + '</p>'}
      <div class="card-foot">
        ${featured ? '<div>' + name + price + '</div>' : price}
        ${ok ? tool('add','plus','Thêm ' + d.name,d.id,'round add') : '<span>Hết món</span>'}
      </div>
    </article>`;
  }

  async function recommendations() {
    const pool = menu.filter(available);
    if (!$('#picks').children.length) {
      const midpoint = Math.floor(pool.length / 2);
      renderPicks([...pool.slice(midpoint), ...pool.slice(0,midpoint)]);
    }
    let ids = [];
    try {
      const result = await api('/ai/recommend', {context:{viewed}});
      ids = result.items.map(item => item.menuItemId);
    } catch { return; }
    if (ids.length) renderPicks([...new Set([...ids, ...pool.map(d => d.id)])].map(menuItem).filter(available));
  }

  function renderPicks(ranked) {
    featuredIds = new Set(ranked.slice(0,3).map(d => d.id));
    $('#suggestions').hidden = !ranked.length;
    $('#picks').innerHTML = ranked.map(d => card(d, true)).join('');
    $('#picks').scrollLeft = 0;
    arrowVisibility();
    renderMenu();
  }

  function arrowVisibility() {
    const list = $('#picks');
    $('#arrows').hidden = list.scrollWidth <= list.clientWidth + 1;
  }

  function slide(direction) {
    const list = $('#picks');
    const end = list.scrollWidth - list.clientWidth;
    const step = list.children[1].offsetLeft - list.children[0].offsetLeft;
    const offset = list.scrollLeft;
    const left = direction > 0 && offset >= end - 2 ? 0
      : direction < 0 && offset < 2 ? end : offset + step * direction;
    list.scrollTo({left, behavior:'smooth'});
  }

  function renderMenu() {
    const groups = new Set(menu.map(d => d.category));
    const categories = [...Object.keys(categoryIcons).filter(c => !c || groups.has(c)),
      ...[...groups].filter(c => !Object.hasOwn(categoryIcons,c))];
    const offset = $('#categories').scrollLeft;
    $('#categories').innerHTML = categories.map(c =>
      `<button class="category" aria-pressed="${c === category}" data-act="category" data-category="${esc(c)}">
        ${icon(Object.hasOwn(categoryIcons,c) ? categoryIcons[c] : 'utensils')}${esc(c || 'Tất cả')}</button>`).join('');
    $('#categories').scrollLeft = offset;
    const q = plain($('#query').value);
    const visible = menu.filter(d => (!category || category === d.category)
      && (!availableOnly || available(d)) && plain(d.name + ' ' + d.description).includes(q));
    if (sort !== 'default') visible.sort((a,b) => (sort === 'asc' ? 1 : -1) * (a.price - b.price));
    else if (!category && !q) visible.sort((a,b) => Number(featuredIds.has(a.id)) - Number(featuredIds.has(b.id)));
    const labels = [availableOnly && 'Còn món', sort === 'desc' && 'Giá giảm dần', sort === 'asc' && 'Giá tăng dần'].filter(Boolean);
    $('#activeFilters').hidden = !labels.length;
    $('#activeFilters').innerHTML = textButton('reset','x',labels.join(' · '),'secondary');
    $('#filterBtn').classList.toggle('active', Boolean(labels.length));
    $('#dishes').innerHTML = visible.length ? visible.map(d => card(d,false)).join('') :
      `<div class="empty">${icon('search-x')}Không tìm thấy món phù hợp${textButton('reset','rotate-ccw','Xóa bộ lọc')}</div>`;
    draw();
  }

  function filters() {
    openPanel('Bộ lọc và sắp xếp', `<form class="stack pad" data-submit="filters">
      ${[['default','Theo thực đơn'],['asc','Giá tăng dần'],['desc','Giá giảm dần']].map(([value,label]) =>
        `<label class="choice"><input type="radio" name="sort" value="${value}" ${value === sort ? 'checked' : ''}>${label}</label>`).join('')}
      <label class="choice"><input type="checkbox" name="available" ${availableOnly ? 'checked' : ''}>Chỉ hiện món còn phục vụ</label>
      <button class="primary">Áp dụng</button></form>`, 'filters');
  }

  function stepper(amount, max, index='') {
    return `<div class="stepper">
      ${tool('less',amount === 1 && index !== '' ? 'trash-2' : 'minus','Giảm số lượng',index,'')}
      <span>${amount}</span><button type="button" title="Tăng số lượng" aria-label="Tăng số lượng" data-act="more" data-id="${index}" ${amount >= max ? 'disabled' : ''}>${icon('plus')}</button></div>`;
  }

  function detail(id) {
    const d = menuItem(id);
    viewed = [id,...viewed.filter(n => n !== id)].slice(0,12);
    write(key + '.viewed',viewed);
    const max = limit(d) - used(id);
    openPanel(d.name, `${picture(d,'class="detail"')}
      <form class="stack pad" data-submit="detail" data-id="${id}">
        <div class="row spread"><small>${esc(d.category)}</small><strong>${money(d.price)}</strong></div>
        <p class="muted">${esc(d.description)}</p>
        ${available(d) && max > 0 ? `
          <label class="field">Ghi chú cho bếp<textarea name="note" rows="2" maxlength="200" placeholder="Ví dụ, ít cay, không hành"></textarea></label>
          <div class="row">${stepper(1,max)}<button class="primary grow" id="addDetails">Thêm · ${money(d.price)}</button></div>
        ` : '<p class="danger">' + (available(d) ? 'Đã đạt giới hạn số lượng.' : 'Món đã hết.') + '</p>'}
      </form>`, 'detail');
  }

  function saveCart() {
    write(key + '.cart', cart);
    $('#cartCount').textContent = cart.reduce((n, line) => n + line.quantity, 0);
    voucher = null;
  }

  function add(id, quantity=1, note='') {
    const d = menuItem(id);
    if (!available(d) || quantity + used(id) > limit(d)) return notice('Đã đạt giới hạn số lượng.');
    const line = cart.find(item => item.menuItemId === id && item.note === note);
    if (line) line.quantity += quantity;
    else cart.push({menuItemId:id,quantity,note});
    saveCart();
    panel.close();
    notice('Đã thêm ' + quantity + ' × ' + d.name);
  }

  function subtotal() {
    return cart.reduce((n,line) => n + (menuItem(line.menuItemId)?.price ?? 0) * line.quantity, 0);
  }

  function totals(total, discount, vat, final, voucherCode, rate) {
    return `<div class="row spread"><span>Tạm tính</span><span>${money(total)}</span></div>
      ${discount ? `<div class="row spread"><span>Ưu đãi ${esc(voucherCode)}</span><span>−${money(discount)}</span></div>` : ''}
      <div class="row spread"><span>Thuế VAT${rate === undefined ? '' : ' (' + Number(rate) + '%)'}</span><span>${money(vat)}</span></div>
      <div class="row spread total"><span>Tổng cộng</span><strong>${money(final)}</strong></div>`;
  }

  function showCart() {
    const total = subtotal();
    const discount = voucher?.discountAmount || 0;
    const tax = Math.round((total - discount) * qr.vatRate / 100);
    const items = cart.map((line,i) => {
      const d = menuItem(line.menuItemId);
      const max = limit(d) - used(line.menuItemId) + line.quantity;
      return `<div class="row dialog-item">${picture(d,'width="68" height="68"')}
        <div class="stack grow">
          <div class="row spread"><strong class="grow">${esc(d?.name || 'Món đã ngừng bán')}</strong>${tool('remove','trash-2','Xóa món',i,'link danger')}</div>
          ${!available(d) || max < line.quantity ? '<small class="danger">Không đủ số lượng.</small>' : ''}
          <div class="row spread">${stepper(line.quantity, max, i)}<strong>${money((d?.price ?? 0)*line.quantity)}</strong></div>
          <input data-note="${i}" maxlength="200" placeholder="Ghi chú cho bếp" aria-label="Ghi chú ${esc(d?.name)}" value="${esc(line.note)}">
        </div>
      </div>`;
    }).join('');
    openPanel('Giỏ hàng · Bàn ' + qr.tableNumber, !items ? empty('shopping-bag','Giỏ hàng đang trống') :
      `<div class="stack pad">${items}
        ${voucher ? textButton('clearVoucher','x',voucher.code,'secondary') : `<form class="row" data-submit="voucher">
          <input name="code" id="voucher" placeholder="Mã ưu đãi" aria-label="Mã ưu đãi" maxlength="40" required>
          <button class="secondary" style="white-space:nowrap">Áp dụng</button></form>`}
        ${totals(total,discount,tax,total-discount+tax,voucher?.code,qr.vatRate)}
        ${textButton('submitOrder','send','Xác nhận gọi món')}
      </div>`, 'cart');
  }

  async function applyVoucher(code) {
    const amount = subtotal();
    const result = await api('/vouchers/' + encodeURIComponent(code) + '?amount=' + amount);
    if (amount !== subtotal()) throw new Error('Giỏ hàng đã thay đổi. Hãy kiểm tra lại mã.');
    voucher = {...result, code};
    if (panel.open && panel.dataset.view === 'cart') showCart();
  }

  async function order() {
    if ($('#voucher')?.value.trim()) {
      await applyVoucher($('#voucher').value.trim().toUpperCase());
      return;
    }
    if (cart.some(line => !available(menuItem(line.menuItemId)) || used(line.menuItemId) > limit(menuItem(line.menuItemId)))) {
      throw new Error('Kiểm tra số lượng món trong giỏ hàng.');
    }
    const created = await api('/orders', {items:cart, voucherCode:voucher?.code});
    cart = [];
    saveCart();
    orders = [created, ...orders.filter(o => o.id !== created.id)];
    updateCounter();
    showOrder(created);
    subscribe();
    recommendations();
  }

  function updateCounter() {
    $('#orderCount').hidden = !orders.some(o => !o.invoiceNumber || o.status !== 'PAID');
  }

  function orderState(o, status) {
    return state(o.confirmed && status === 'PENDING' ? 'CONFIRMED' : status);
  }

  function historyPanel() {
    const list = orders.map(o =>
      `<button class="history stack" data-act="showOrder" data-id="${o.id}">
        <span class="row spread fill"><strong>Đơn #${o.id} · Bàn ${esc(o.tableNumber)}</strong>${orderState(o,o.status)}</span>
        <small>${when(o.createdAt)}</small>
        <span class="fill grow">${o.items.map(line => line.quantity + ' × ' + esc(line.name)).join(', ')}</span>
        <span class="row spread fill"><small>${o.invoiceNumber ? 'Đã thanh toán' : 'Chưa thanh toán'}</small><strong>${money(o.finalAmount)}</strong></span>
      </button>`).join('');
    openPanel('Đơn của tôi', list ? `<div class="stack pad">${list}</div>` : empty('receipt-text','Chưa có đơn hàng'), 'orders');
  }

  function connection() {
    if ($('#connection')) {
      $('#connection').innerHTML = `<span class="online ${live ? '' : 'offline'}"></span>${live ? 'Đang cập nhật trực tiếp' : 'Đang kết nối…'}`;
    }
  }

  function showOrder(o) {
    selectedOrder = o.id;
    const lines = o.items.map(line =>
      `<div class="row dialog-item">
        ${picture(menuItem(line.menuItemId),'width="56" height="56"')}
        <div class="grow">
          <strong>${esc(line.name)}</strong>
          <small>${line.quantity} × ${money(line.unitPrice)}</small>
          ${line.note ? '<small>' + esc(line.note) + '</small>' : ''}
        </div>
        ${orderState(o,line.status)}
      </div>`).join('');
    const methods = [['VNPAY','VNPay Sandbox',qr.vnpay],['BANK_TRANSFER','Chuyển khoản ngân hàng',qr.bank],['DEMO','Mô phỏng thanh toán',qr.demo]].filter(option => option[2]);
    const receipt = o.invoiceNumber ?
      `<h3>Hóa đơn ${esc(o.invoiceNumber)}</h3><p>Đã thanh toán · ${o.method === 'DEMO' ? 'Mô phỏng' : esc(o.method)}</p><small>${when(o.paidAt)}</small>${textButton('print','printer','In hóa đơn')}` :
      methods.length ? `<form data-submit="payment" class="stack">
        ${methods.map(([method,label],i) =>
          `<label class="choice"><input type="radio" name="method" value="${method}" ${i ? '' : 'checked'}>${label}</label>`).join('')}
        <button class="primary">${icon('credit-card')}Thanh toán ${money(o.finalAmount)}</button>
      </form>` : '<p>Vui lòng thanh toán với nhân viên.</p>';
    openPanel('Đơn #' + o.id, `<div class="stack pad">
        <div class="row spread"><strong>Bếp Mộc · Bàn ${esc(o.tableNumber)}</strong>${orderState(o,o.status)}</div>
        <div class="row spread"><small>${when(o.createdAt)}</small><small id="connection"></small></div>
        ${lines}
        ${totals(o.totalAmount,o.discountAmount,o.vatAmount,o.finalAmount,o.voucherCode,o.vatRate)}
        ${receipt}
        ${textButton('home','book-open','Gọi thêm món','secondary')}
      </div>`, 'order','orders');
    connection();
  }

  async function refreshOrders() {
    const revision = ++orderRevision;
    const list = await api('/orders');
    if (revision !== orderRevision) return;
    orders = list;
    updateCounter();
    if (!panel.open) return;
    const offset = panel.scrollTop;
    if (panel.dataset.view === 'orders') historyPanel();
    if (panel.dataset.view === 'order') {
      const order = orders.find(o => o.id === selectedOrder);
      const method = panel.querySelector('[name=method]:checked')?.value;
      if (order) showOrder(order);
      if (method) {
        const checked = panel.querySelector(`[value="${method}"]`);
        if (checked) checked.checked = true;
      }
    }
    panel.scrollTop = offset;
  }

  function subscribe() {
    stopLive?.();
    clearInterval(livePoll);
    livePoll = setInterval(() => refreshOrders().catch(() => {}), 5000);
    live = false;
    if (!window.subscribeLive) return;
    const topics = ['/topic/table/' + qr.tableId, ...orders.filter(o => o.status !== 'PAID').map(o => '/topic/order/' + o.id)];
    const sync = () => refreshOrders().catch(error => notice(error.message));
    stopLive = window.subscribeLive({
      token:user?.token, sessionToken, topics,
      onOpen() { clearInterval(livePoll); livePoll = null; live = true; connection(); sync(); },
      onClose() { live = false; connection(); },
      onEvent(event) {
        if (event.type === 'MENU_CHANGED' || event.type === 'ORDER_CREATED') {
          api('/menu').then(items => {
            menu = items;
            renderMenu();
            if (event.type === 'MENU_CHANGED') recommendations();
          }).catch(error => notice(error.message));
        }
        sync();
      }
    });
  }

  function auth(register=false) {
    if (user) return openPanel('Tài khoản', `<div class="stack pad">
      <div class="grow"><h3>${esc(user.fullName)}</h3><small>${esc(user.username)}</small></div>
      ${textButton('orders','receipt-text','Lịch sử đơn hàng','secondary')}
      ${textButton('logout','log-out','Đăng xuất','link')}</div>`, 'profile');
    const title = register ? 'Đăng ký' : 'Đăng nhập';
    openPanel(title, `<form class="stack pad" data-submit="${register ? 'register' : 'login'}">
      ${register ? '<label class="field">Họ và tên<input name="fullName" autocomplete="name" required maxlength="120"></label>' : ''}
      <label class="field">Tên đăng nhập<input name="username" autocomplete="username" pattern="[A-Za-z0-9._\\-]{3,48}" title="Từ 3 đến 48 chữ cái không dấu, chữ số, dấu chấm, gạch dưới hoặc gạch ngang" required></label>
      <label class="field">Mật khẩu<input name="password" type="password" autocomplete="${register ? 'new-password' : 'current-password'}" minlength="8" maxlength="64" required></label>
      <button class="primary">${title}</button>
      ${register ? textButton('profile','log-in','Đã có tài khoản? Đăng nhập','link') : textButton('register','user-plus','Tạo tài khoản khách hàng','link')}
      <a href="/ops/" class="link">${icon('briefcase-business')}Dành cho nhân viên</a>
    </form>`, 'profile');
  }

  function profile() {
    $('#profile').innerHTML = user ? esc(user.fullName.trim().split(/\s+/).pop()[0].toUpperCase()) : icon('user-round');
    $('#profile').title = user?.fullName || 'Tài khoản';
    draw();
  }

  async function setUser(account) {
    if (account && account.role !== 'CUSTOMER') throw new Error('Vui lòng đăng nhập tại trang dành cho nhân viên.');
    user = account;
    write('bm.customer',user);
    profile();
    panel.close();
    orders = [];
    updateCounter();
    if (qr) {
      await refreshOrders();
      subscribe();
      recommendations();
    } else {
      await init();
    }
    notice(account ? 'Đã đăng nhập' : 'Đã đăng xuất');
  }

  function callStaff() {
    openPanel('Gọi nhân viên', `<form class="stack pad" data-submit="request">
      <h3>Bàn ${esc(qr.tableNumber)}</h3>
      <label class="field">Yêu cầu của bạn<textarea name="note" rows="3" maxlength="160" placeholder="Ví dụ, thêm chén và đũa"></textarea></label>
      <button class="primary">${icon('concierge-bell')}Gửi yêu cầu</button>
      </form>`, 'call');
  }

  async function perform(form) {
    const data = Object.fromEntries(new FormData(form));
    switch (form.dataset.submit) {
      case 'filters':
        sort = data.sort;
        availableOnly = !!data.available;
        renderMenu();
        panel.close();
        break;
      case 'detail':
        add(Number(form.dataset.id), Number($('.stepper span').textContent),data.note.trim());
        break;
      case 'voucher': await applyVoucher(data.code.trim().toUpperCase()); break;
      case 'payment': {
        const result = await api('/payments/create', {orderId:selectedOrder,method:data.method});
        location.assign(result.paymentUrl);
        break;
      }
      case 'request':
        await api('/requests', {note:data.note.trim() || 'Khách cần hỗ trợ tại bàn'});
        panel.close();
        notice('Đã gửi yêu cầu tới nhân viên');
        break;
      case 'login': case 'register':
        await setUser(await api('/auth/' + form.dataset.submit, data));
        break;
    }
  }

  function changeAmount(action,index) {
    const current = panel.scrollTop;
    const delta = action === 'less' ? -1 : 1;
    if (panel.dataset.view === 'detail') {
      const dish = menuItem(Number($('form[data-submit="detail"]').dataset.id));
      const step = $('.stepper');
      const amount = Math.max(1, Number(step.querySelector('span').textContent) + delta);
      step.outerHTML = stepper(amount,limit(dish) - used(dish.id));
      $('#addDetails').textContent = 'Thêm · ' + money(dish.price * amount);
      draw();
    } else {
      if (action === 'remove' || cart[index].quantity + delta === 0) cart.splice(index,1);
      else cart[index].quantity += delta;
      saveCart();
      showCart();
    }
    panel.scrollTop = current;
  }

  async function action(button) {
    const {act} = button.dataset;
    const id = Number(button.dataset.id);
    if (!qr && !['profile','register','logout','close','retry','home'].includes(act)) {
      return notice('Vui lòng mở lại mã QR của bàn.');
    }
    switch (act) {
      case 'close': panel.close(); break;
      case 'retry': await init(); break;
      case 'prev': case 'next': slide(act === 'prev' ? -1 : 1); break;
      case 'filters': filters(); break;
      case 'home': case 'reset':
        panel.close();
        category = '';
        $('#query').value = '';
        availableOnly = false;
        sort = 'default';
        renderMenu();
        if (act === 'home') window.scrollTo({top:0,behavior:'smooth'});
        break;
      case 'category':
        category = button.dataset.category;
        renderMenu();
        $('#categories [aria-pressed=true]').scrollIntoView({block:'nearest',inline:'nearest'});
        break;
      case 'detail': detail(id); break;
      case 'add': add(id); break;
      case 'more': case 'less': case 'remove': changeAmount(act,id); break;
      case 'clearVoucher': voucher = null; showCart(); break;
      case 'cart': showCart(); break;
      case 'submitOrder': await order(); break;
      case 'call': callStaff(); break;
      case 'orders': await refreshOrders(); historyPanel(); break;
      case 'showOrder': showOrder(await api('/orders/' + id)); break;
      case 'print': window.print(); break;
      case 'profile': auth(); break;
      case 'register': auth(true); break;
      case 'logout': await setUser(null); break;
    }
  }

  async function run(work) {
    if (submitting) return;
    submitting = true;
    if ($('#error')) $('#error').textContent = '';
    try { await work(); }
    catch (error) { notice(error.message); }
    finally { submitting = false; }
  }

  document.addEventListener('click', event => {
    const button = event.target.closest('[data-act]');
    if (button) run(() => action(button));
  });
  panel.addEventListener('click', event => {
    if (event.target !== panel || submitting) return;
    const rect = panel.getBoundingClientRect();
    if (event.clientX < rect.left || event.clientX > rect.right || event.clientY < rect.top || event.clientY > rect.bottom) panel.close();
  });
  panel.addEventListener('submit', event => {
    event.preventDefault();
    run(() => perform(event.target));
  });
  panel.addEventListener('input', event => {
    const index = event.target.dataset.note;
    if (index !== undefined) {
      cart[index].note = event.target.value;
      write(key + '.cart',cart);
    }
  });
  $('#query').addEventListener('input',renderMenu);
  window.addEventListener('resize',arrowVisibility);

  async function init() {
    profile();
    $('#brand').href = requestedCode ? '/?table=' + encodeURIComponent(requestedCode) : '/';
    try {
      qr = await api(requestedCode ? '/qr/' + encodeURIComponent(requestedCode) : '/qr/auto');
      sessionToken = qr.sessionToken;
      write(key,sessionToken);
      menu = qr.menu;
      $('#tableName').textContent = 'Bàn ' + qr.tableNumber;
      $('#startup').hidden = true;
      $('#content').hidden = false;
      saveCart();
      renderMenu();
      recommendations();
      if (qr.reassigned) notice('Bàn bạn chọn đang có khách. Đã chuyển sang Bàn ' + qr.tableNumber + '.');
    } catch (error) {
      $('#startup').innerHTML = `<div class="empty">${icon('scan-line')}${esc(error.message)}${textButton('retry','refresh-cw','Thử lại')}</div>`;
      draw();
      return;
    }
    try {
      await refreshOrders();
      subscribe();
      const returned = Number(params.get('order'));
      if (returned) showOrder(await api('/orders/' + returned));
    } catch (error) { notice(error.message); }
  }
  init();
})();

