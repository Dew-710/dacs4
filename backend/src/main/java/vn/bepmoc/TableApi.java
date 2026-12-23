package vn.bepmoc;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.util.*;
import static vn.bepmoc.Db.check;

@RestController
@RequestMapping("/api")
class TableApi {
    private final Db db;
    private final Access access;
    private final MenuApi menu;
    private final Cache cache;
    @Value("${app.public-url}") String url;
    @Value("${app.demo}") boolean demo;
    @Value("${app.vnpay-code}") String code;
    @Value("${app.vnpay-secret}") String secret;
    TableApi(Db db,Access access,MenuApi menu,Cache cache){
        this.db=db;this.access=access;this.menu=menu;this.cache=cache;
    }
    @GetMapping("/qr/{tableCode}") @Transactional
    Map<String,Object> qr(@PathVariable String tableCode,HttpServletRequest req){
        cache.limit("qr:"+req.getRemoteAddr(),120);
        var requested=db.one("select * from dining_tables where qr_code=? for update",tableCode);
        var result=open(requested);
        return response(result.table(),result.session(),result.reassigned());
    }
    /** Opens a session for a visitor who followed the public link without a table QR. */
    @GetMapping("/qr/auto") @Transactional
    Map<String,Object> autoQr(HttpServletRequest req){
        cache.limit("qr:"+req.getRemoteAddr(),120);
        var result=open(null);
        return response(result.table(),result.session(),result.reassigned());
    }
    private Map<String,Object> response(Row t,Row s,boolean reassigned){
        return Map.of("tableId",t.id(),"tableNumber",t.str("tableNumber"),"sessionToken",s.str("sessionToken"),
            "reassigned",reassigned,
            "menu",menu.menu(),"vatRate",db.one("select vat_rate from settings where id=1").num("vatRate"),
            "bank",db.find("select id from settings where id=1 and sieuthicode_url is not null and sieuthicode_token is not null and bank_account is not null")!=null,
            "demo",demo,"vnpay",!code.isBlank()&&!secret.isBlank());
    }
    private record Opened(Row table,Row session,boolean reassigned){}
    private Opened open(Row requested){
        String token=access.sessionToken();
        if(requested==null && token!=null && !token.isBlank()){
            var current=db.find("""
                select t.* from dining_tables t join table_sessions s on s.table_id=t.id
                where s.session_token=? and s.status='OPEN' and s.expires_at>current_timestamp
                """,token);
            if(current!=null){
                var session=db.one("select * from table_sessions where session_token=?",token);
                return new Opened(current,session,false);
            }
        }
        if(requested!=null){
            check(!"RESERVED".equals(requested.str("status")),409,"Bàn đã được đặt. Vui lòng liên hệ nhân viên.");
            var current=db.find("select * from table_sessions where table_id=? and session_token=? and status='OPEN' and expires_at>current_timestamp",requested.id(),token);
            if(current!=null) return new Opened(requested,current,false);
            var occupied=db.find("select id from table_sessions where table_id=? and status='OPEN' and expires_at>current_timestamp",requested.id());
            if(occupied==null && "FREE".equals(requested.str("status"))) return new Opened(requested,start(requested),false);
        }
        Row available=db.find("""
            select * from dining_tables t
            where t.status='FREE' and not exists (
                select 1 from table_sessions s where s.table_id=t.id and s.status='OPEN' and s.expires_at>current_timestamp
            ) order by t.id limit 1 for update
            """);
        check(available!=null,409,"Không còn bàn trống. Vui lòng liên hệ nhân viên.");
        return new Opened(available,start(available),requested!=null);
    }
    private Row start(Row t){
        String token=UUID.randomUUID().toString();
        long id=db.insert("insert into table_sessions(table_id,session_token,expires_at) values(?,?,?)",
            t.id(),token,LocalDateTime.now().plusHours(4));
        cache.set("qr:"+token,""+t.id(),14400);
        if(!"OCCUPIED".equals(t.str("status"))) status(t.id(),"OCCUPIED");
        return db.one("select * from table_sessions where id=?",id);
    }
    Row active(){
        String token=access.sessionToken();
        String cached=cache.get("qr:"+token);
        Row row=cached==null?db.find("select table_id from table_sessions where session_token=?",token):null;
        check(cached!=null||row!=null,401,"Vui lòng quét lại mã QR.");
        long id=cached==null?row.num("tableId"):Long.parseLong(cached);
        db.one("select id from dining_tables where id=? for update",id);
        var s=db.find("select * from table_sessions where table_id=? and session_token=? and status='OPEN' and expires_at>current_timestamp",id,token);
        check(s!=null,401,"Phiên đã kết thúc. Vui lòng quét lại QR.");
        return s;
    }
    Row assist(long id){
        var t=db.one("select * from dining_tables where id=? for update",id);
        check(!"RESERVED".equals(t.str("status")),409,"Hãy xác nhận khách đặt bàn đã đến.");
        return start(t);
    }
    private void status(long id,String status){
        db.update("update dining_tables set status=? where id=?",status,id);
        db.event("FREE".equals(status)?"TABLE_SESSION_CLOSED":"TABLE_CHANGED",id,0);
        cache.invalidate("tables");
    }
    @GetMapping("/tables")
    List<Row> tables(){
        access.staff();
        var cached=cache.get("tables");
        if(cached!=null) try{return Arrays.asList(db.mapper.readValue(cached,Row[].class));}catch(Exception ignored){}
        var result=db.rows("select * from dining_tables order by id");
        cache.set("tables",db.json(result),15);
        return result;
    }
    @PostMapping("/tables/{id}/open") @Transactional
    void open(@PathVariable long id){
        var user=access.staff();
        assist(id);
        db.audit(user.id(),"OPEN","TABLE",id);
    }
    @PostMapping("/tables/{id}/close") @Transactional
    void close(@PathVariable long id){
        var user=access.staff();
        var table=db.one("select * from dining_tables where id=? for update",id);
        check(!"RESERVED".equals(table.str("status")),409,"Bàn có lịch đặt.");
        check(db.find("select o.id from orders o join table_sessions s on o.table_session_id=s.id where s.table_id=? and o.status<>'PAID'",id)==null,
            409,"Vẫn còn món chưa phục vụ hoặc đơn chưa thanh toán.");
        db.update("update table_sessions set ended_at=current_timestamp,status='CLOSED' where table_id=? and status='OPEN'",id);
        db.update("update service_requests set resolved=true where table_id=?",id);
        status(id,"FREE");
        db.audit(user.id(),"CLOSE","TABLE",id);
    }
    @GetMapping(value="/tables/{id}/qr.png",produces="image/png")
    byte[] png(@PathVariable long id,@RequestParam(required=false) String baseUrl) throws Exception {
        access.staff();
        var base=baseUrl==null?url:baseUrl;
        check(base.matches("https?://[a-zA-Z0-9.:-]+/?"),400,"Địa chỉ không hợp lệ.");
        String target=base.replaceAll("/$","")+"/?table="+db.one("select qr_code from dining_tables where id=?",id).str("qrCode");
        var out=new ByteArrayOutputStream();
        MatrixToImageWriter.writeToStream(new QRCodeWriter().encode(target, BarcodeFormat.QR_CODE,420,420),"PNG",out);
        return out.toByteArray();
    }
    @PostMapping("/tables/{id}/rotate") @Transactional
    Row rotate(@PathVariable long id){
        var u=access.require("ADMIN");
        db.update("update dining_tables set qr_code=? where id=?",UUID.randomUUID().toString(),id);
        cache.invalidate("tables");
        db.audit(u.id(),"ROTATE","TABLE",id);
        return db.one("select * from dining_tables where id=?",id);
    }

    record Booking(long tableId,@NotBlank @Size(max=120) String customerName,@NotBlank @Size(max=24) String phone,
                   @Positive int partySize,@NotNull @Future LocalDateTime bookingTime){}
    @GetMapping("/bookings")
    List<Row> bookings(){access.staff();return db.rows("select * from bookings order by booking_time desc");}
    @PostMapping("/bookings") @Transactional
    Row book(@Valid @RequestBody Booking b){
        var u=access.staff();
        var t=db.one("select * from dining_tables where id=? for update",b.tableId);
        check("FREE".equals(t.str("status"))&&t.num("capacity")>=b.partySize,409,"Bàn bận hoặc không đủ chỗ.");
        long id=db.insert("insert into bookings(table_id,customer_name,phone,party_size,booking_time) values(?,?,?,?,?)",
            b.tableId,b.customerName,b.phone,b.partySize,b.bookingTime);
        status(b.tableId,"RESERVED");
        db.audit(u.id(),"CREATE","BOOKING",id);
        return db.one("select * from bookings where id=?",id);
    }
    record Seating(@NotNull @Pattern(regexp="SEATED|CANCELLED") String status){}
    @PatchMapping("/bookings/{id}") @Transactional
    void seat(@PathVariable long id,@RequestBody @Valid Seating form){
        var u=access.staff();
        var b=db.one("select * from bookings where id=? for update",id);
        check("BOOKED".equals(b.str("status")),409,"Lịch đã được xử lý.");
        db.update("update bookings set status=? where id=?",form.status,id);
        status(b.num("tableId"),form.status.equals("SEATED")?"OCCUPIED":"FREE");
        db.audit(u.id(),form.status,"BOOKING",id);
    }
    record Help(@NotBlank @Size(max=300) String note){}
    @PostMapping("/requests") @Transactional
    void help(@RequestBody @Valid Help h){
        var s=active();
        cache.limit("requests:"+s.num("tableId"),10);
        db.update("insert into service_requests(table_id,note) values(?,?)",s.num("tableId"),h.note);
        db.event("SERVICE_REQUEST",s.num("tableId"),0);
    }
    @GetMapping("/requests")
    List<Row> requests(){
        access.staff();
        return db.rows("select r.*, t.table_number from service_requests r join dining_tables t on r.table_id=t.id where not resolved order by r.id");
    }
    @PostMapping("/requests/{id}/resolve") @Transactional
    void resolve(@PathVariable long id){
        var u=access.staff();
        db.update("update service_requests set resolved=true where id=?",id);
        db.audit(u.id(),"RESOLVE","REQUEST",id);
        db.event("REQUEST_RESOLVED",0,0);
    }
}
