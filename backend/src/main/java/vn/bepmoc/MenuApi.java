package vn.bepmoc;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static vn.bepmoc.Db.check;

@RestController
@RequestMapping("/api")
class MenuApi {
    private final Db db;
    private final Access access;
    private final Cache cache;
    MenuApi(Db db,Access access,Cache cache){this.db=db;this.access=access;this.cache=cache;}
    private static final String SELECT="""
        select m.*, c.name as category from menu_items m join categories c on c.id=m.category_id
        where m.status<>'DELETED'
        """;

    @GetMapping("/menu")
    List<Row> menu(){
        String cached=cache.get("menu");
        if(cached!=null) try{return Arrays.asList(db.mapper.readValue(cached,Row[].class));}catch(Exception ignored){}
        var result=db.rows(SELECT+" order by m.id");
        cache.set("menu",db.json(result),30);
        return result;
    }
    @GetMapping("/menu/{id}")
    Row detail(@PathVariable long id){return db.one(SELECT+" and m.id=?",id);}
    record Dish(@NotBlank @Size(max=120) String name,@NotBlank @Size(max=80) String category,
        @Size(max=600) String description,@Size(max=1024) @Pattern(regexp="(/(?!/)|https?://)[^\\s<>\"]*|") String imageUrl,
        @Min(1) @Max(100000000) long price,@NotNull @Pattern(regexp="AVAILABLE|SOLD_OUT") String status,
        @Min(0) @Max(100000) int stockQuantity){}
    private long category(String name){
        Row c=db.find("select id from categories where name=?",name.strip());
        return c==null? db.insert("insert into categories(name) values(?)",name.strip()) : c.id();
    }
    @PostMapping("/menu") @Transactional
    Row create(@Valid @RequestBody Dish d){
        Row u=access.manager();
        long id=db.insert("insert into menu_items(name,category_id,description,image_url,price,status,stock_quantity) values(?,?,?,?,?,?,?)",
            d.name,category(d.category),d.description,d.imageUrl,d.price,d.status,d.stockQuantity);
        changed(u,id,"CREATE");
        return detail(id);
    }
    @PutMapping("/menu/{id}") @Transactional
    Row edit(@PathVariable long id,@Valid @RequestBody Dish d){
        Row u=access.manager();
        db.update("update menu_items set name=?,category_id=?,description=?,image_url=?,price=?,status=?,stock_quantity=? where id=? and status<>'DELETED'",
            d.name,category(d.category),d.description,d.imageUrl,d.price,d.status,d.stockQuantity,id);
        changed(u,id,"EDIT");
        return detail(id);
    }
    @DeleteMapping("/menu/{id}") @Transactional
    void delete(@PathVariable long id){
        Row u=access.manager();
        detail(id);
        db.update("update menu_items set status='DELETED' where id=?",id);
        changed(u,id,"DELETE");
    }
    private void changed(Row user,long id,String action){
        db.audit(user.id(),action,"MENU",id);
        cache.invalidate("menu");
        db.event("MENU_CHANGED",0,0);
    }

    @GetMapping("/vouchers/{code}")
    Map<String,Long> preview(@PathVariable String code,@RequestParam long amount){
        check(amount>0 && amount<=500000000000L,400,"Tổng tiền không hợp lệ.");
        return discount(code,amount,false);
    }
    Map<String,Long> discount(String code,long amount,boolean redeem){
        var v=db.find("select * from vouchers where code=?"+(redeem?" for update":""),code.strip().toUpperCase(Locale.ROOT));
        var today=java.time.LocalDate.now();
        check(v!=null && v.num("used")<v.num("usageLimit") && amount>=v.num("minOrder")
            && !today.isBefore((java.time.LocalDate)v.get("validFrom")) && !today.isAfter((java.time.LocalDate)v.get("validTo")),
            400,"Mã giảm giá không hợp lệ, đã hết lượt hoặc chưa đạt mức tối thiểu.");
        if(redeem)db.update("update vouchers set used=used+1 where id=?",v.id());
        return Map.of("discountAmount",Math.round(amount*v.num("discountValue")/100.0),"discountValue",v.num("discountValue"));
    }
}
