package vn.bepmoc;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.text.Normalizer;
import java.util.*;
import java.util.stream.Collectors;
import java.net.http.*;
import java.io.ByteArrayOutputStream;
import com.fasterxml.jackson.databind.JsonNode;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import static vn.bepmoc.Db.check;

@RestController
@RequestMapping("/api/payments")
class PaymentApi {
    private final Db db;
    private final Access access;
    @Value("${app.demo}") boolean demo;
    @Value("${app.vnpay-code}") String code;
    @Value("${app.vnpay-secret}") String secret;
    @Value("${app.public-url}") String base;
    private static final DateTimeFormatter STAMP=DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    PaymentApi(Db db,Access access){this.db=db;this.access=access;}
    record Start(long orderId,@NotNull @Pattern(regexp="DEMO|VNPAY|BANK_TRANSFER") String method){}

    @PostMapping("/create") @Transactional
    Map<String,String> create(@Valid @RequestBody Start form,HttpServletRequest req){
        access.order(form.orderId);
        var user=access.user();
        check(!Access.is(user,"KITCHEN"),403,"Bếp không được thu tiền.");
        boolean local=form.method.equals("DEMO");
        check(local?demo:form.method.equals("VNPAY")?configured():bankConfigured(),503,"Phương thức thanh toán chưa được cấu hình.");
        var o=db.one("select * from orders where id=? for update",form.orderId);
        var p=db.find("select * from payments where order_id=?",o.id());
        check(p==null||!"PAID".equals(p.str("status")),409,"Đơn đã thanh toán.");
        String ref=form.method.equals("BANK_TRANSFER")
            ?UUID.randomUUID().toString().replace("-","").substring(0,12).toUpperCase(Locale.ROOT)
            :UUID.randomUUID().toString().replace("-","");
        if(p==null){
            db.update("insert into payments(order_id,method,amount,transaction_ref) values(?,?,?,?)",o.id(),form.method,o.num("finalAmount"),ref);
        }else if(p.str("method").equals("VNPAY") && "PENDING".equals(p.str("status")) &&
            ((LocalDateTime)p.get("createdAt")).plusMinutes(15).isAfter(LocalDateTime.now())){
            check(!local,409,"Giao dịch VNPay đang chờ kết quả.");
            ref=p.str("transactionRef");
        }else{
            db.update("update payments set method=?,transaction_ref=?,created_at=current_timestamp,status='PENDING' where id=?",form.method,ref,p.id());
        }
        boolean staff=Access.is(user,"MANAGER","ADMIN","STAFF");
        String url=local?"/api/payments/demo/"+ref+(staff?"?staff=true":""):
            form.method.equals("VNPAY")?vnpay(ref,o,req.getRemoteAddr()):"/api/payments/bank/"+ref+(staff?"?staff=true":"");
        return Map.of("paymentUrl",url);
    }
    private boolean configured(){return !code.isBlank()&&!secret.isBlank();}
    private Row bankSettings(){return db.one("select * from settings where id=1");}
    private boolean bankConfigured(){var s=bankSettings();return !blank(s.str("sieuthicodeUrl"))&&!blank(s.str("sieuthicodeToken"))&&!blank(s.str("bankAccount"));}
    private static boolean blank(String value){return value==null||value.isBlank();}
    private static String html(String value){
        if(value==null)return "";
        return value.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
            .replace("\"","&quot;").replace("'","&#39;");
    }
    private static String bankCode(Row settings){
        if(!blank(settings.str("bankCode")))return settings.str("bankCode").strip();
        String name=Normalizer.normalize(Optional.ofNullable(settings.str("bankName")).orElse(""),Normalizer.Form.NFD)
            .replaceAll("\\p{M}","").replaceAll("[^A-Za-z0-9]","").toUpperCase(Locale.ROOT);
        if(name.contains("MBBANK")||name.equals("MB"))return "MB";
        if(name.contains("VIETCOMBANK")||name.equals("VCB"))return "VCB";
        if(name.contains("VIETINBANK")||name.equals("ICB"))return "ICB";
        if(name.contains("AGRIBANK")||name.equals("VBA"))return "VBA";
        if(name.contains("TECHCOMBANK")||name.equals("TCB"))return "TCB";
        if(name.contains("ACB"))return "ACB";
        if(name.contains("BIDV"))return "BIDV";
        if(name.contains("SACOMBANK")||name.equals("STB"))return "STB";
        if(name.contains("VPBANK")||name.equals("VPB"))return "VPB";
        if(name.contains("TPBANK")||name.equals("TPB"))return "TPB";
        return name;
    }
    private static String bankBin(Row settings){
        String code=bankCode(settings).toUpperCase(Locale.ROOT);
        if(code.matches("[0-9]{6}"))return code;
        return switch(code){
            case "MB" -> "970422"; case "VCB" -> "970436"; case "ICB" -> "970415";
            case "VBA" -> "970405"; case "BIDV" -> "970418"; case "TCB" -> "970407";
            case "ACB" -> "970416"; case "VPB" -> "970432"; case "TPB" -> "970423";
            case "STB" -> "970403"; case "VIB" -> "970441"; case "HDB" -> "970437";
            case "OCB" -> "970448"; case "MSB" -> "970426"; case "SHB" -> "970443";
            default -> "";
        };
    }
    private static String tlv(String id,String value){
        if(value.length()>99)throw new IllegalArgumentException("Dữ liệu VietQR quá dài.");
        return id+"%02d".formatted(value.length())+value;
    }
    static String crc16(String value){
        int crc=0xffff;
        for(byte item:value.getBytes(StandardCharsets.US_ASCII)){
            crc^=(item&0xff)<<8;
            for(int bit=0;bit<8;bit++)crc=(crc&0x8000)!=0?(crc<<1)^0x1021:crc<<1;
            crc&=0xffff;
        }
        return "%04X".formatted(crc);
    }
    static String vietQrPayload(String bin,String account,long amount,String content){
        check(bin.matches("[0-9]{6}"),503,"Mã ngân hàng VietQR không hợp lệ.");
        check(account!=null&&account.matches("[A-Za-z0-9]{3,19}"),503,"Số tài khoản không hợp lệ để tạo VietQR.");
        check(amount>0,503,"Số tiền VietQR không hợp lệ.");
        check(content!=null&&content.length()<=25&&content.matches("[A-Za-z0-9 ]+"),503,"Nội dung VietQR không hợp lệ.");
        String beneficiary=tlv("00",bin)+tlv("01",account);
        String provider=tlv("00","A000000727")+tlv("01",beneficiary)+tlv("02","QRIBFTTA");
        String data=tlv("00","01")+tlv("01","12")+tlv("38",provider)+tlv("53","704")+
            tlv("54",Long.toString(amount))+tlv("58","VN")+tlv("62",tlv("08",content))+"6304";
        return data+crc16(data);
    }
    private static String transferContent(Row settings,String ref){
        String prefix=blank(settings.str("bankTransferPrefix"))?"BEPMOC":settings.str("bankTransferPrefix").strip();
        int available=25-prefix.length()-1;
        check(available>=8,503,"Tiền tố chuyển khoản quá dài để tạo VietQR.");
        return prefix+" "+ref.substring(0,Math.min(ref.length(),available));
    }
    private String vnpay(String ref,Row order,String ip){
        var v=new TreeMap<String,String>();
        v.put("vnp_Version","2.1.0");
        v.put("vnp_Command","pay");
        v.put("vnp_TmnCode",code);
        v.put("vnp_Amount",Long.toString(order.num("finalAmount")*100));
        v.put("vnp_CurrCode","VND");
        v.put("vnp_TxnRef",ref);
        v.put("vnp_OrderInfo","Thanh toan don "+order.id());
        v.put("vnp_OrderType","other");
        v.put("vnp_Locale","vn");
        v.put("vnp_ReturnUrl",base+"/api/payments/return");
        v.put("vnp_IpAddr","0:0:0:0:0:0:0:1".equals(ip)?"127.0.0.1":ip);
        var at=(LocalDateTime)db.one("select created_at from payments where transaction_ref=?",ref).get("createdAt");
        v.put("vnp_CreateDate",STAMP.format(at));
        v.put("vnp_ExpireDate",STAMP.format(at.plusMinutes(15)));
        String query=sorted(v);
        return "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html?"+query+"&vnp_SecureHash="+sign(query);
    }
    static String sorted(Map<String,String> values){
        return values.entrySet().stream().filter(e->e.getKey().matches("vnp_[a-zA-Z0-9_]+") && !e.getKey().startsWith("vnp_SecureHash") && !e.getValue().isEmpty())
            .sorted(Map.Entry.comparingByKey())
            .map(e->e.getKey()+"="+URLEncoder.encode(e.getValue(),StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
    }
    String sign(String input){
        try{
            Mac h=Mac.getInstance("HmacSHA512");
            h.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA512"));
            return HexFormat.of().formatHex(h.doFinal(input.getBytes(StandardCharsets.UTF_8)));
        }catch(Exception e){throw new IllegalStateException(e);}
    }
    private boolean valid(Map<String,String> values){
        return configured() && code.equals(values.get("vnp_TmnCode")) &&
            MessageDigest.isEqual(sign(sorted(values)).getBytes(StandardCharsets.US_ASCII),
                values.getOrDefault("vnp_SecureHash","").toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
    }
    private static Map<String,String> reply(String status,String text){return Map.of("RspCode",status,"Message",text);}
    @RequestMapping(value="/callback",method={RequestMethod.GET,RequestMethod.POST}) @Transactional
    Map<String,String> callback(@RequestParam Map<String,String> values){
        if(!valid(values)) return reply("97","Invalid signature");
        var p=locked(values.get("vnp_TxnRef"),"VNPAY");
        if(p==null) return reply("01","Order not found");
        if(!Long.toString(p.num("amount")*100).equals(values.get("vnp_Amount")))return reply("04","Invalid amount");
        if(!"PENDING".equals(p.str("status")))return reply("02","Order already confirmed");
        if("00".equals(values.get("vnp_ResponseCode")) && "00".equals(values.get("vnp_TransactionStatus"))) complete(p);
        else db.update("update payments set status='FAILED' where id=?",p.id());
        return reply("00","Confirm Success");
    }
    private Row locked(String ref,String method){
        var p=db.find("select order_id from payments where transaction_ref=? and method=?",ref,method);
        if(p==null)return null;
        db.one("select id from orders where id=? for update",p.num("orderId"));
        return db.find("select * from payments where transaction_ref=? and method=? for update",ref,method);
    }
    private Row summary(String ref){
        return db.one("""
            select p.*,t.qr_code,t.id as table_id from payments p join orders o on o.id=p.order_id
            join table_sessions s on s.id=o.table_session_id join dining_tables t on t.id=s.table_id where p.transaction_ref=?
            """,ref);
    }
    private void complete(Row p){
        if("PAID".equals(p.str("status")))return;
        long order=p.num("orderId");
        db.update("update payments set status='PAID', paid_at=current_timestamp where id=?",p.id());
        db.update("update orders set confirmed=true,status=case when status='SERVED' then 'PAID' else status end where id=?",order);
        db.update("insert into invoices(order_id,invoice_number,vat_amount,total) select id,?,vat_amount,final_amount from orders where id=?","BM-"+order,order);
        db.audit(null,"SETTLE","PAYMENT",p.id());
        db.event("PAYMENT_COMPLETED",summary(p.str("transactionRef")).num("tableId"),order);
    }
    private String destination(Row p,boolean staff){
        return staff?"/ops/":"/?table="+p.str("qrCode")+"&order="+p.num("orderId");
    }
    private ResponseEntity<Void> redirect(Row p,boolean staff){
        return ResponseEntity.status(303).location(URI.create(destination(p,staff))).build();
    }
    @GetMapping("/return")
    ResponseEntity<Void> back(@RequestParam Map<String,String> values){
        check(valid(values),400,"Chữ ký không hợp lệ.");
        return redirect(summary(values.get("vnp_TxnRef")),false);
    }

    @GetMapping(value="/demo/{ref}",produces="text/html;charset=UTF-8")
    String demoPage(@PathVariable String ref,@RequestParam(defaultValue="false") boolean staff){
        var p=summary(ref);
        check(demo&&"DEMO".equals(p.str("method")),404,"Không tìm thấy giao dịch.");
        String amount=java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(p.num("amount"));
        return """
            <!doctype html><html lang="vi"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <meta name="referrer" content="no-referrer"><title>Thanh toán thử | Bếp Mộc</title>
            <link rel="icon" href="/assets/brand.svg"><link rel="stylesheet" href="/assets/fonts.css">
            <style>body{margin:0;background:#f6f7f3;color:#153e31;font:16px 'Be Vietnam Pro',sans-serif}
            main{margin:12vh auto;background:white;max-width:380px;padding:32px;border:1px solid #dde4dc;border-radius:8px}
            h1{font-size:22px}strong{display:block;font-size:32px;margin:24px 0}
            button,a{display:block;font:inherit;padding:14px;text-align:center;cursor:pointer;color:inherit}
            button{background:#174d38;color:white;border:0;width:100%%;border-radius:6px}
            small{color:#a54723}</style><main><small>Bếp Mộc · Mô phỏng</small>
            <h1>Thanh toán đơn #%d</h1><strong>%s ₫</strong><p>Giao dịch thử nghiệm, không trừ tiền.</p>
            <form method="post"><button>Xác nhận thanh toán</button></form><a href="%s">Quay lại</a></main></html>
            """.formatted(p.num("orderId"),amount,destination(p,staff));
    }
    @PostMapping("/demo/{ref}") @Transactional
    ResponseEntity<Void> settle(@PathVariable String ref,@RequestParam(defaultValue="false") boolean staff){
        var p=locked(ref,"DEMO");
        check(demo&&p!=null,404,"Giao dịch không tồn tại.");
        complete(p);
        return redirect(summary(ref),staff);
    }

    @GetMapping(value="/bank/{ref}",produces="text/html;charset=UTF-8")
    String bankPage(@PathVariable String ref,@RequestParam(defaultValue="false") boolean staff){
        var p=summary(ref); check(bankConfigured()&&"BANK_TRANSFER".equals(p.str("method")),404,"Không tìm thấy giao dịch.");
        var s=bankSettings();
        String content=transferContent(s,ref);
        String amount=java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(p.num("amount"));
        String owner=blank(s.str("bankAccountName"))?s.str("bankName"):s.str("bankAccountName");
        check(!bankBin(s).isBlank(),503,"Chưa có mã ngân hàng VietQR hợp lệ.");
        String qr="/api/payments/bank/"+ref+"/qr.png";
        return """
            <!doctype html><html lang="vi"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="referrer" content="no-referrer"><title>Chuyển khoản | Bếp Mộc</title><link rel="icon" href="/assets/brand.svg"><link rel="stylesheet" href="/assets/fonts.css"><style>body{font:16px 'Be Vietnam Pro',Arial,sans-serif;background:#f6f7f3;color:#153e31;margin:0}main{max-width:430px;margin:5vh auto;background:#fff;padding:28px;border:1px solid #dde4dc;border-radius:8px}h1{font:700 30px 'Lora',serif;margin:18px 0 6px}.amount{display:block;font-size:30px;margin:12px 0}.qr{display:block;width:min(100%%,320px);height:auto;aspect-ratio:1;margin:18px auto;border-radius:6px}.label{margin:15px 0 7px}.value{display:flex;align-items:center;gap:8px;padding:6px 6px 6px 12px;background:#f0f4ef;border-radius:5px;word-break:break-all}.value span{flex:1}.copy,.retry{border:0;border-radius:5px;font:inherit;cursor:pointer}.copy{padding:8px 10px;background:#fff;color:#174d38}.retry{padding:10px 14px;background:#174d38;color:#fff}.state{margin-top:20px}.state small{display:block;color:#5e7068;margin-top:6px}@media(max-width:520px){main{margin:0;border-width:0;padding:22px;min-height:100vh}}</style><main><small>Bếp Mộc · Chuyển khoản</small><h1>Thanh toán đơn #%d</h1><b class="amount">%s ₫</b><img class="qr" src="%s" alt="Mã QR chuyển khoản %s ₫" width="320" height="320"><p>Quét mã bằng ứng dụng ngân hàng. Số tiền và nội dung chuyển khoản đã được điền sẵn.</p><p>Ngân hàng: <b>%s</b></p><p class="label">Số tài khoản</p><div class="value"><span id="account">%s</span><button class="copy" data-copy="account">Sao chép</button></div><p>Chủ tài khoản: <b>%s</b></p><p class="label">Nội dung chuyển khoản</p><div class="value"><span id="content">%s</span><button class="copy" data-copy="content">Sao chép</button></div><div class="state"><p id="state">Đang tự động kiểm tra giao dịch…</p><button id="retry" class="retry" type="button">Kiểm tra lại</button><small>Trang sẽ tự chuyển về đơn hàng sau khi nhận được tiền.</small></div><script>const state=document.querySelector('#state'),retry=document.querySelector('#retry');let timer;document.querySelectorAll('[data-copy]').forEach(b=>b.onclick=async()=>{await navigator.clipboard.writeText(document.querySelector('#'+b.dataset.copy).textContent);const old=b.textContent;b.textContent='Đã chép';setTimeout(()=>b.textContent=old,1200)});async function poll(){clearTimeout(timer);retry.disabled=true;state.textContent='Đang kiểm tra giao dịch…';try{const r=await fetch('/api/payments/check/%s',{cache:'no-store'}),d=await r.json();if(d.paid){state.textContent='Đã nhận thanh toán';location.href='%s';return}state.textContent=d.error||'Chưa nhận được giao dịch. Hệ thống sẽ tiếp tục kiểm tra.'}catch(e){state.textContent='Không thể kết nối để kiểm tra. Vui lòng thử lại.'}finally{retry.disabled=false;timer=setTimeout(poll,5000)}}retry.onclick=poll;poll();</script></main></html>""".formatted(p.num("orderId"),amount,qr,amount,html(blank(s.str("bankName"))?"Ngân hàng":s.str("bankName")),html(s.str("bankAccount")),html(owner),html(content),ref,html(destination(p,staff)));
    }

    @GetMapping(value="/bank/{ref}/qr.png",produces=MediaType.IMAGE_PNG_VALUE)
    ResponseEntity<byte[]> bankQr(@PathVariable String ref){
        var p=summary(ref);
        check(bankConfigured()&&"BANK_TRANSFER".equals(p.str("method")),404,"Không tìm thấy giao dịch.");
        var s=bankSettings();
        String payload=vietQrPayload(bankBin(s),s.str("bankAccount"),p.num("amount"),transferContent(s,ref));
        try{
            var out=new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(new QRCodeWriter().encode(payload,BarcodeFormat.QR_CODE,520,520),"PNG",out);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(out.toByteArray());
        }catch(Exception ex){throw new IllegalStateException("Không thể tạo ảnh VietQR.",ex);}
    }

    @GetMapping("/check/{ref}") @Transactional
    Map<String,Object> checkBank(@PathVariable String ref){
        var p=locked(ref,"BANK_TRANSFER"); check(p!=null,404,"Không tìm thấy giao dịch.");
        if("PAID".equals(p.str("status"))) return Map.of("paid",true);
        var s=bankSettings(); String url=s.str("sieuthicodeUrl").replace("{TOKEN}",URLEncoder.encode(s.str("sieuthicodeToken"),StandardCharsets.UTF_8));
        try{
            var request=java.net.http.HttpRequest.newBuilder(URI.create(url)).timeout(java.time.Duration.ofSeconds(15)).GET().build();
            var json=java.net.http.HttpClient.newHttpClient().send(request,HttpResponse.BodyHandlers.ofString()).body();
            JsonNode root=db.mapper.readTree(json); String needle=transferContent(s,ref);
            if(matches(root,needle,p.num("amount"))){complete(p);return Map.of("paid",true);}
            return Map.of("paid",false);
        }catch(Exception ex){return Map.of("paid",false,"error","Chưa thể kiểm tra giao dịch, hệ thống sẽ thử lại.");}
    }

    @PostMapping(value="/webhook", consumes="application/json") @Transactional
    Map<String,Object> webhook(@RequestBody JsonNode payload,@RequestHeader Map<String,String> headers){
        var s=bankSettings(); String expected=s.str("sieuthicodeWebhookSecret");
        check(!blank(expected),401,"Webhook chưa được cấu hình.");
        String supplied=headers.getOrDefault("x-webhook-secret",
            headers.getOrDefault("x-api-key",headers.getOrDefault("signature",""))).strip();
        if(supplied.isEmpty() && payload.isObject()){
            for(String key:List.of("secret","token","apiKey","api_key")) if(payload.has(key)) {supplied=payload.get(key).asText();break;}
        }
        check(MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),supplied.getBytes(StandardCharsets.UTF_8)),401,"Webhook secret không hợp lệ.");
        var matched=findWebhookPayment(payload,s);
        if(matched==null)return Map.of("success",true,"paid",false);
        if(!"PAID".equals(matched.str("status"))) complete(matched);
        return Map.of("success",true,"paid",true,"reference",matched.str("transactionRef"));
    }
    @PostMapping(value="/webhook", consumes=MediaType.APPLICATION_FORM_URLENCODED_VALUE) @Transactional
    Map<String,Object> webhookForm(@RequestParam Map<String,String> form,@RequestHeader Map<String,String> headers){
        return webhook(db.mapper.valueToTree(form),headers);
    }
    private Row findWebhookPayment(JsonNode node,Row settings){
        if(node.isObject()){
            String text=node.toString();
            var payments=db.rows("select * from payments where method='BANK_TRANSFER' and status='PENDING' order by id");
            for(var p:payments){
                String needle=transferContent(settings,p.str("transactionRef"));
                if(text.toUpperCase(Locale.ROOT).contains(needle.toUpperCase(Locale.ROOT)) && webhookAmount(node)==p.num("amount") && webhookCredit(node)) return p;
            }
            for(JsonNode child:node){var found=findWebhookPayment(child,settings);if(found!=null)return found;}
        } else if(node.isArray()) for(JsonNode child:node){var found=findWebhookPayment(child,settings);if(found!=null)return found;}
        return null;
    }
    private long webhookAmount(JsonNode node){
        for(String key:List.of("amount","creditAmount","totalAmount","Amount")) if(node.has(key)) try{return Long.parseLong(node.get(key).asText().replaceAll("[^0-9]",""));}catch(Exception ignored){}
        return 0;
    }
    private boolean webhookCredit(JsonNode node){
        String text=node.toString().toUpperCase(Locale.ROOT);
        return !text.contains("DBIT")&&!text.contains("DEBIT")&&(!node.has("CD")||"C".equalsIgnoreCase(node.get("CD").asText())||"IN".equalsIgnoreCase(node.get("CD").asText())||!node.has("CD"));
    }
    private boolean matches(JsonNode node,String needle,long amount){
        if(node.isObject()){
            String text=node.toString().toUpperCase(Locale.ROOT); boolean hasText=text.contains(needle.toUpperCase(Locale.ROOT));
            long value=0; for(String k:List.of("amount","creditAmount","totalAmount","Amount")){if(node.has(k)){try{value=Long.parseLong(node.get(k).asText().replaceAll("[^0-9]",""));}catch(Exception ignored){}}}
            boolean credit=!text.contains("DBIT")&&!text.contains("DEBIT")&&(!node.has("CD")||"C".equalsIgnoreCase(node.get("CD").asText())||!node.has("CD"));
            if(hasText&&credit&&value==amount)return true;
            for(JsonNode child:node)if(matches(child,needle,amount))return true;
        } else if(node.isArray()) for(JsonNode child:node)if(matches(child,needle,amount))return true;
        return false;
    }
}
