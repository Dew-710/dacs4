package vn.bepmoc;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.*;
import static vn.bepmoc.Db.check;

@RestController
@RequestMapping("/api")
class AdminApi {
    private final Db db;
    private final Access access;
    private final Cache cache;
    private final AiApi ai;
    AdminApi(Db db,Access access,Cache cache,AiApi ai){this.db=db;this.access=access;this.cache=cache;this.ai=ai;}

    @GetMapping("/inventory")
    List<Row> inventory(){access.manager();return db.rows("select * from ingredients order by id");}
    record Stock(long id,@NotNull @Digits(integer=9,fraction=3) BigDecimal quantity){}
    @PutMapping("/inventory") @Transactional
    Row adjust(@Valid @RequestBody Stock form){
        var u=access.manager();
        check(form.quantity.signum()!=0&&db.update("update ingredients set stock_quantity=stock_quantity+? where id=? and stock_quantity+?>=0",
            form.quantity,form.id,form.quantity)==1,400,"Số lượng không hợp lệ hoặc kho không đủ.");
        db.update("insert into inventory_transactions(ingredient_id,type,quantity,reference) values(?,?,?,?)",
            form.id,form.quantity.signum()>0?"IN":"OUT",form.quantity.abs(),"USER-"+u.id());
        db.audit(u.id(),"ADJUST","INGREDIENT",form.id);
        return db.one("select * from ingredients where id=?",form.id);
    }
    @GetMapping("/admin/vouchers")
    List<Row> vouchers(){access.manager();return db.rows("select * from vouchers order by id desc");}
    record Voucher(@NotNull @Pattern(regexp="[a-zA-Z0-9_-]{1,32}") String code,@Min(1) @Max(100) int discountValue,
                   @PositiveOrZero long minOrder,@NotNull LocalDate validTo,@Positive int usageLimit){}
    @PostMapping("/admin/vouchers") @Transactional
    Row createVoucher(@Valid @RequestBody Voucher v){
        var u=access.manager();
        long id=db.insert("insert into vouchers(code,discount_value,min_order,valid_to,usage_limit) values(?,?,?,?,?)",
            v.code.toUpperCase(Locale.ROOT),v.discountValue,v.minOrder,v.validTo,v.usageLimit);
        db.audit(u.id(),"CREATE","VOUCHER",id);
        return db.one("select * from vouchers where id=?",id);
    }
    @PutMapping("/admin/vouchers/{id}") @Transactional
    Row editVoucher(@PathVariable long id,@Valid @RequestBody Voucher v){
        var u=access.manager();
        db.update("update vouchers set code=?,discount_value=?,min_order=?,valid_to=?,usage_limit=? where id=?",
            v.code.toUpperCase(Locale.ROOT),v.discountValue,v.minOrder,v.validTo,v.usageLimit,id);
        db.audit(u.id(),"EDIT","VOUCHER",id);
        return db.one("select * from vouchers where id=?",id);
    }
    private static final String USERS="select id,username,full_name,role,status from users ";
    @GetMapping("/admin/users")
    List<Row> users(){
        var u=access.manager();
        return db.rows(USERS+(Access.is(u,"ADMIN")?"":"where role in ('STAFF','KITCHEN') ")+"order by id");
    }
    record Account(@NotNull @Pattern(regexp="[a-zA-Z0-9._-]{3,48}") String username,
        @Size(min=8,max=64) String password,@NotBlank @Size(max=120) String fullName,
        @NotNull @Pattern(regexp="STAFF|KITCHEN|ADMIN|MANAGER|CUSTOMER") String role,
        @NotNull @Pattern(regexp="ACTIVE|DISABLED") String status){}
    private Row allowed(Account form){
        var u=access.manager();
        check(Access.is(u,"ADMIN")||Set.of("STAFF","KITCHEN").contains(form.role),403,"Vai trò không được phép.");
        return u;
    }
    @PostMapping("/admin/users") @Transactional
    Row createUser(@Valid @RequestBody Account form){
        var u=allowed(form);
        check(form.password!=null&&!form.password.isBlank(),400,"Cần nhập mật khẩu.");
        long id=db.insert("insert into users(username,password_hash,full_name,role,status) values(?,?,?,?,?)",
            form.username.toLowerCase(Locale.ROOT),access.encoder.encode(form.password),form.fullName,form.role,form.status);
        db.audit(u.id(),"CREATE","USER",id);
        return db.one(USERS+"where id=?",id);
    }
    @PutMapping("/admin/users/{id}") @Transactional
    Row editUser(@PathVariable long id,@Valid @RequestBody Account form){
        var u=allowed(form);
        var old=db.one(USERS+"where id=? for update",id);
        check(id!=u.id() && (Access.is(u,"ADMIN")||Access.is(old,"STAFF","KITCHEN")),403,"Không thể sửa tài khoản này.");
        db.update("update users set full_name=?,role=?,status=?,token_version=token_version+1 where id=?",form.fullName,form.role,form.status,id);
        if(form.password!=null)db.update("update users set password_hash=? where id=?",access.encoder.encode(form.password),id);
        db.audit(u.id(),"EDIT","USER",id);
        return db.one(USERS+"where id=?",id);
    }
    @GetMapping("/admin/logs")
    List<Row> logs(){
        access.require("ADMIN");
        return db.rows("select a.*,u.username from audit_logs a left join users u on a.user_id=u.id order by a.id desc limit 250");
    }
    @GetMapping("/admin/settings")
    Row settings(){
        access.require("ADMIN");
        var result=db.one("select vat_rate,sieuthicode_url,sieuthicode_token,bank_account,bank_name,bank_code,bank_account_name,bank_transfer_prefix,sieuthicode_webhook_secret,(select count(*) from realtime_outbox where status='PENDING') as pending_events from settings where id=1");
        result.put("database","UP");
        result.put("redis",cache.enabled?"UP":"LOCAL");
        if(cache.enabled) try{cache.redis.hasKey("bm:menu");}catch(Exception ex){result.put("redis","DOWN");}
        var health=ai.health();
        result.put("ai",health==null?"DOWN":"UP");
        result.put("modelVersion",health==null?"":health.path("forecastModel").asText());
        return result;
    }
    record Tax(@NotNull @Min(0) @Max(100) Integer vatRate,
        @Size(max=500) String sieuthicodeUrl,@Size(max=300) String sieuthicodeToken,
        @Size(max=32) String bankAccount,@Size(max=120) String bankName,@Size(max=32) String bankCode,
        @Size(max=160) String bankAccountName,@Size(max=32) String bankTransferPrefix,
        @Size(max=300) String sieuthicodeWebhookSecret){}
    @PutMapping("/admin/settings") @Transactional
    void settings(@Valid @RequestBody Tax tax){
        var u=access.require("ADMIN");
        db.update("update settings set vat_rate=?,sieuthicode_url=coalesce(?,sieuthicode_url),sieuthicode_token=coalesce(?,sieuthicode_token),bank_account=coalesce(?,bank_account),bank_name=coalesce(?,bank_name),bank_code=coalesce(?,bank_code),bank_account_name=coalesce(?,bank_account_name),bank_transfer_prefix=coalesce(?,bank_transfer_prefix),sieuthicode_webhook_secret=coalesce(?,sieuthicode_webhook_secret) where id=1",
            tax.vatRate,blank(tax.sieuthicodeUrl),blank(tax.sieuthicodeToken),blank(tax.bankAccount),blank(tax.bankName),blank(tax.bankCode),blank(tax.bankAccountName),blank(tax.bankTransferPrefix),blank(tax.sieuthicodeWebhookSecret));
        db.audit(u.id(),"UPDATE_SETTINGS","SETTINGS",1);
    }
    private static String blank(String value){return value==null||value.isBlank()?null:value.strip();}
    @GetMapping("/admin/dashboard/revenue")
    Map<String,Object> revenue(@RequestParam(defaultValue="7") int days){
        access.manager();
        check(days>=1&&days<=365,400,"Kỳ báo cáo từ 1 đến 365 ngày.");
        LocalDate start=LocalDate.now().minusDays(days-1);
        var byDay=new TreeMap<LocalDate,Row>();
        for(var r:db.rows("""
            select cast(issued_at as date) as report_date,sum(total) as revenue,count(*) as orders
            from invoices where issued_at>=? group by cast(issued_at as date)
            """,start.minusDays(days).atStartOfDay()))byDay.put((LocalDate)r.get("reportDate"),r);
        long revenue=0,orders=0,prevRevenue=0,prevOrders=0;
        List<Object> series=new ArrayList<>();
        for(int n=-days;n<days;n++){
            var date=start.plusDays(n);
            var row=byDay.get(date);
            long amount=row==null?0:row.num("revenue"), count=row==null?0:row.num("orders");
            if(n<0){prevRevenue+=amount;prevOrders+=count;}
            else{
                revenue+=amount; orders+=count;
                series.add(Map.of("date",date,"revenue",amount,"orders",count));
            }
        }
        return Map.of("series",series,"revenue",revenue,"orders",orders,"previousRevenue",prevRevenue,"previousOrders",prevOrders,
            "topItems",db.rows("""
                select oi.name,sum(oi.quantity) as quantity from invoices i join order_items oi on i.order_id=oi.order_id
                where i.issued_at>=? group by oi.name order by quantity desc limit 8
                """,start.atStartOfDay()));
    }
}
