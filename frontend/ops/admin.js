import { $, h, icon, roles, session, state, dialog, actions, api, mutate, button, tool, badge, empty, head, search, grid, segments, field, select, modal, fmt, money, date, time } from './ui.js'
export { dashboard, forecast } from './reports.js'

const edit = (action,id) => tool(action,'pencil','Chỉnh sửa',id)
const create = (action,name) => button(action,'plus',name,'','primary')
const save = (path, id, data) => mutate(path + (id ? '/' + id : ''),id ? 'PUT' : 'POST',data,'Đã lưu thay đổi')
const positive = 'required min="1"'
const nonnegative = 'required min="0"'
const row = async (path, id) => id ? (await api(path)).find(r => r.id === id) : {}
const photos = url => url && /^(https?:\/\/|\/[^/])/.test(url)
  ? `<img class="thumb" alt="" loading="lazy" referrerpolicy="no-referrer" src="${h(url)}">` : icon('utensils')

export async function menu() {
  const data = await api('/menu')
  return head('Thực đơn',search('Tìm món, danh mục') + create('food','Thêm món')) +
    grid(['Tên món','Danh mục','Đơn giá','Còn lại','Trạng thái',''],data.map(m => [
      `<div class="dish">${photos(m.imageUrl)}<b>${h(m.name)}</b></div>`, h(m.category), money(m.price),
      fmt(m.stockQuantity), m.status === 'AVAILABLE' && m.stockQuantity > 0 ? badge('Đang bán','ok') : badge('Hết món','warn'),
      edit('food',m.id) + tool('remove','trash-2','Xóa món',m.id,'danger')
    ]))
}

actions.food = async id => {
  const m = await row('/menu', id)
  modal(id ? 'Sửa món' : 'Thêm món', field('name','Tên món',m.name)
    + field('category','Danh mục',m.category)
    + `<label>Mô tả<textarea name="description" maxlength="500">${h(m.description)}</textarea></label>`
    + field('imageUrl','Đường dẫn ảnh',m.imageUrl,'text','placeholder="/assets/1.jpg"')
    + `<div class="pair">${field('price','Giá (₫)',m.price,'number',positive)}
        ${field('stockQuantity','Số suất',m.stockQuantity,'number',nonnegative)}</div>`
    + select('status','Trạng thái',{AVAILABLE:'Đang bán',SOLD_OUT:'Hết món'},m.status), 'Lưu món', data => {
    if (data.imageUrl && !/^((https?:\/\/)|\/[^/])/.test(data.imageUrl)) throw Error('Đường dẫn ảnh cần bắt đầu bằng / hoặc https://')
    return save('/menu',id,data)
  })
}
actions.remove = (id, btn) => modal('Xóa món',`<p>Xóa ${h($('b', btn.closest('tr')).textContent)} khỏi thực đơn?</p>`,
  'Xóa món', () => mutate('/menu/' + id,'DELETE',undefined,'Đã xóa món'),true)

export async function inventory() {
  const data = await api('/inventory')
  const low = data.filter(i => i.stockQuantity <= i.minThreshold)
  const group = state.stock || 'all'
  return head('Kho nguyên liệu', search('Tìm nguyên liệu') + segments('stock',{all:'Tất cả',low:`Sắp hết (${low.length})`},group)) +
    grid(['Nguyên liệu','Tồn kho','Ngưỡng cảnh báo','Trạng thái',''],(group === 'low' ? low : data).map(i => [
      `<b>${h(i.name)}</b>`, fmt(i.stockQuantity) + ' ' + h(i.unit), fmt(i.minThreshold) + ' ' + h(i.unit),
      i.stockQuantity <= i.minThreshold ? badge('Cần bổ sung','warn') : badge('Đủ hàng','ok'),
      button('adjust','arrow-right-left','Nhập / xuất',i.id)
    ]))
}
actions.adjust = async id => {
  const i = await row('/inventory',id)
  modal(i.name, `<p>Hiện còn <b>${fmt(i.stockQuantity)} ${h(i.unit)}</b></p>`
    + select('direction','Giao dịch',{IN:'Nhập kho',OUT:'Xuất kho'})
    + field('quantity',`Số lượng (${i.unit})`,'','number','required min="0.001" step="0.001"'),'Cập nhật', data =>
    mutate('/inventory','PUT',{id,quantity:(data.direction === 'OUT' ? -1 : 1) * data.quantity},'Đã cập nhật kho'))
}

export async function vouchers() {
  const data = await api('/admin/vouchers')
  return head('Khuyến mãi',search('Tìm mã') + create('voucher','Thêm mã')) +
    grid(['Mã','Mức giảm','Đơn tối thiểu','Hạn cuối','Đã dùng','Trạng thái',''],data.map(v => [
      `<b>${h(v.code)}</b>`,fmt(v.discountValue)+'%',money(v.minOrder), date(v.validTo),
      fmt(v.used) + ' / ' + fmt(v.usageLimit),
      new Date(v.validTo+'T23:59:59') < new Date() ? badge('Hết hạn') :
        v.used >= v.usageLimit ? badge('Hết lượt','warn') : badge('Còn hiệu lực','ok'),edit('voucher',v.id)
    ]))
}
actions.voucher = async id => {
  const path = '/admin/vouchers'
  const v = await row(path,id)
  modal(id ? 'Sửa mã' : 'Thêm mã', field('code','Mã khuyến mãi',v.code)
    + field('discountValue','Giảm giá (%)',v.discountValue,'number',positive + ' max="100"')
    + field('minOrder','Giá trị đơn tối thiểu (₫)',v.minOrder || 0,'number',nonnegative)
    + field('validTo','Hạn sử dụng',v.validTo,'date')
    + field('usageLimit','Số lượt tối đa',v.usageLimit,'number',positive), 'Lưu mã', data => save(path,id,data))
}

export async function accounts() {
  const list = await api('/admin/users')
  return head(session.user.role === 'ADMIN' ? 'Tài khoản' : 'Nhân viên', search('Tìm tên, vai trò') + create('user','Thêm tài khoản')) +
    grid(['Họ và tên','Tên đăng nhập','Vai trò','Trạng thái',''],list.map(u => [
      `<b>${h(u.fullName)}</b>`,h(u.username),h(roles[u.role]),
      u.status === 'ACTIVE' ? badge('Đang hoạt động','ok') : badge('Đã khóa','warn'),
      u.id === session.user.id ? badge('Bạn') : edit('user',u.id)
    ]))
}
actions.user = async id => {
  const path = '/admin/users'
  const u = await row(path,id)
  const options = session.user.role === 'ADMIN' ? roles : { STAFF:roles.STAFF,KITCHEN:roles.KITCHEN }
  modal(id ? 'Sửa tài khoản' : 'Thêm tài khoản', field('fullName','Họ và tên',u.fullName)
    + field('username','Tên đăng nhập',u.username,'text',id ? 'readonly' : 'required autocomplete="off"')
    + field('password',id ? 'Mật khẩu mới (tùy chọn)' : 'Mật khẩu','','password',`${id ? '' : 'required'} minlength="8" autocomplete="new-password"`)
    + select('role','Vai trò',options,u.role)
    + select('status','Trạng thái',{ACTIVE:'Đang hoạt động',DISABLED:'Khóa tài khoản'},u.status), 'Lưu tài khoản', data => {
    if (!data.password) delete data.password
    return save(path,id,data)
  })
}

export async function logs() {
  const list = await api('/admin/logs')
  return head('Nhật ký hoạt động',search('Tìm tài khoản, hành động')) + grid(['Thời gian','Tài khoản','Hành động','Đối tượng','ID'],list.map(l => [
    time(l.createdAt) + ' · ' + date(l.createdAt),h(l.username || 'Hệ thống'),h(l.action),h(l.entity),h(l.entityId)
  ]))
}

export async function settings() {
  const s = await api('/admin/settings')
  const health = v => v === 'UP' ? badge('Hoạt động','ok') : v === 'LOCAL' ? badge('Cục bộ') : badge(v,'warn')
  return head('Hệ thống') + grid(['Thông số','Giá trị',''], [
    ['Thuế VAT',fmt(s.vatRate) + '%',edit('vat',s.vatRate)],['Cơ sở dữ liệu',health(s.database),''],
    ['Redis',health(s.redis),''],['Dịch vụ AI',health(s.ai),''],['Phiên bản mô hình',h(s.modelVersion),''],
    ['Sự kiện chờ phát',fmt(s.pendingEvents),''],['Thanh toán Sieuthicode',s.sieuthicodeUrl ? health('UP') : badge('Chưa cấu hình','warn'),tool('bank','landmark','Cấu hình chuyển khoản')]
  ])
}
actions.vat = rate => modal('Thiết lập thuế',field('vatRate','Thuế VAT (%)',rate,'number',nonnegative + ' max="100"'),
  'Lưu',data => mutate('/admin/settings','PUT',data,'Đã lưu thuế VAT'))
actions.bank = async () => { const s=await api('/admin/settings'); modal('Thanh toán chuyển khoản',
  field('vatRate','Thuế VAT (%)',s.vatRate,'number',nonnegative + ' max="100"')+
  field('sieuthicodeUrl','URL lịch sử giao dịch (dùng {TOKEN})',s.sieuthicodeUrl,'url','placeholder="https://api.sieuthicode.net/historyapimbbank/{TOKEN}"')+
  field('sieuthicodeToken','Token Sieuthicode',s.sieuthicodeToken,'password','autocomplete="off"')+
  field('bankAccount','Số tài khoản nhận',s.bankAccount)+field('bankName','Tên ngân hàng hiển thị',s.bankName)+
  field('bankCode','Mã ngân hàng VietQR (ví dụ MB, VCB)',s.bankCode)+field('bankAccountName','Tên chủ tài khoản',s.bankAccountName)+
  field('bankTransferPrefix','Tiền tố nội dung chuyển khoản',s.bankTransferPrefix || 'BEPMOC','text','maxlength="32"')+
  field('sieuthicodeWebhookSecret','Webhook secret',s.sieuthicodeWebhookSecret,'password','autocomplete="new-password"')+
  `<small>Webhook URL: ${h(location.origin + '/api/payments/webhook')}</small>`, 'Lưu cấu hình',data => mutate('/admin/settings','PUT',data,'Đã lưu cấu hình thanh toán')) }

export async function qr() {
  const data = await api('/tables')
  return head('Mã QR bàn') + grid(['Số bàn','Khu vực','Số chỗ','Mã bàn',''],data.map(t => [
    `<b>Bàn ${h(t.tableNumber)}</b>`,h(t.zone),fmt(t.capacity),h(t.qrCode),
    button('showQr','qr-code','Xem QR',t.id) + tool('rotate','refresh-cw','Đổi mã bàn',t.id)
  ]))
}

actions.showQr = async (id,btn) => {
  const tr = btn.closest('tr')
  const title = $('b',tr).textContent
  const code = tr.cells[3].textContent
  const path = `/tables/${id}/qr.png?baseUrl=`
  const origin = location.origin
  const png = URL.createObjectURL(await api(path + encodeURIComponent(origin)))
  const link = origin + '/?table=' + encodeURIComponent(code)
  modal('QR · ' + title, `<div class="qr">
    <img src="${png}" alt="Mã QR ${h(title)}">
    <a href="${h(link)}" target="_blank" rel="noopener">${h(link)}</a>
    <a class="btn primary" href="${png}" download="${h(code)}.png">${icon('download')}Tải mã QR</a>
    ${['localhost','127.0.0.1','[::1]'].includes(location.hostname) ?
      '<small>Mã localhost chỉ hoạt động trên máy này.</small>' : ''}
  </div>`)
  dialog.addEventListener('close', () => URL.revokeObjectURL(png), {once:true})
}
actions.rotate = (id,btn) => modal('Đổi mã bàn',`<p>Đổi mã cho ${h($('b',btn.closest('tr')).textContent)}? Mã QR cũ sẽ hết hiệu lực.</p>`,
  'Đổi mã',() => mutate(`/tables/${id}/rotate`,'POST',undefined,'Đã đổi mã bàn'),true)
