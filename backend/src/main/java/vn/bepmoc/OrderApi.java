package vn.bepmoc;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.*;
import static vn.bepmoc.Db.check;

@RestController
@RequestMapping("/api/orders")
class OrderApi {
    private final Db db;
    private final Access access;
    private final Cache cache;
    private final TableApi tables;
    private final MenuApi menu;
    OrderApi(Db db,Access access,Cache cache,TableApi tables,MenuApi menu){
        this.db=db;this.access=access;this.cache=cache;this.tables=tables;this.menu=menu;
    }
    private static final String SELECT="""
        select o.*, t.id as table_id,t.table_number,p.method,p.paid_at,i.invoice_number
        from orders o join table_sessions s on s.id=o.table_session_id join dining_tables t on t.id=s.table_id
        left join payments p on p.order_id=o.id left join invoices i on i.order_id=o.id
        """;
    @GetMapping
    List<Row> list(){
        var user=access.user();
        var orders=Access.is(user,"STAFF","KITCHEN","MANAGER","ADMIN")?
            db.rows(SELECT+" where o.status<>'PAID' order by o.id"):
            db.rows(SELECT+" where o.customer_id=? or (o.customer_id is null and s.session_token=?) order by o.id desc limit 100",
                user==null?-1:user.id(),access.sessionToken());
        if(!orders.isEmpty()){
            Map<Long,List<Row>> lines=new HashMap<>();
            for(var o:orders){var items=new ArrayList<Row>();lines.put(o.id(),items);o.put("items",items);}
            String ids=String.join(",", Collections.nCopies(orders.size(),"?"));
            for(var line:db.rows("select * from order_items where order_id in ("+ids+") order by id",lines.keySet().toArray()))
                lines.get(line.num("orderId")).add(line);
        }
        return orders;
    }
    @GetMapping("/{id}")
    Row detail(@PathVariable long id){
        access.order(id);
        return load(id);
    }
    private Row load(long id){
        var row=db.one(SELECT+" where o.id=?",id);
        row.put("items",db.rows("select * from order_items where order_id=? order by id",id));
        return row;
    }
    record Line(@Positive long menuItemId,@Min(1) @Max(50) int quantity,@Size(max=300) String note){}
    record Cart(Long tableId,@NotEmpty @Size(max=50) List<@NotNull @Valid Line> items,@Size(max=32) String voucherCode){}

    @PostMapping @Transactional
    Row create(@Valid @RequestBody Cart cart){
        Row user=access.user();
        boolean staff=cart.tableId!=null && Access.is(user,"STAFF","MANAGER","ADMIN");
        Row s=staff?tables.assist(cart.tableId):tables.active();
        long table=s.num("tableId");
        Long uid=Access.is(user,"CUSTOMER")?user.id():null;
        Map<Long,Row> prices=new HashMap<>();
        Map<Long,BigDecimal> usage=new TreeMap<>();
        long total=0;
        // All transactions acquire menu and ingredient locks in ascending id order.
        for(Line l:cart.items.stream().sorted(Comparator.comparingLong(Line::menuItemId)).toList()){
            var dish=db.one("select * from menu_items where id=? for update",l.menuItemId);
            check("AVAILABLE".equals(dish.str("status")) && dish.num("stockQuantity")>=l.quantity,409,dish.str("name")+" đã hết hoặc chưa đủ số lượng.");
            prices.put(dish.id(),dish);
            total+=dish.num("price")*l.quantity;
            db.update("update menu_items set stock_quantity=stock_quantity-? where id=?",l.quantity,dish.id());
            for(var ing:db.rows("select * from menu_item_ingredients where menu_item_id=?",dish.id()))
                usage.merge(ing.num("ingredientId"),((BigDecimal)ing.get("quantity")).multiply(BigDecimal.valueOf(l.quantity)),BigDecimal::add);
        }
        String code=cart.voucherCode==null?"":cart.voucherCode.strip().toUpperCase(Locale.ROOT);
        long discount=code.isEmpty()?0:menu.discount(code,total,true).get("discountAmount");
        long rate=db.one("select vat_rate from settings where id=1").num("vatRate");
        long vat=Math.round((total-discount)*rate/100.0);
        long id=db.insert("""
            insert into orders(table_session_id,customer_id,confirmed,total_amount,vat_rate,vat_amount,voucher_code,discount_amount,final_amount)
            values(?,?,?,?,?,?,?,?,?)
            """,s.id(),uid,staff,total,rate,vat,code,discount,total-discount+vat);
        for(Line l:cart.items){
            var dish=prices.get(l.menuItemId);
            long item=db.insert("insert into order_items(order_id,menu_item_id,name,quantity,unit_price,note) values(?,?,?,?,?,?)",
                id,dish.id(),dish.str("name"),l.quantity,dish.num("price"),l.note);
            history(item,"PENDING",user);
        }
        usage.forEach((key,qty)->{
            check(db.update("update ingredients set stock_quantity=stock_quantity-? where id=? and stock_quantity>=?",qty,key,qty)==1,
                409,"Không đủ nguyên liệu. Vui lòng chọn món khác.");
            db.update("insert into inventory_transactions(ingredient_id,type,quantity,reference) values(?,'OUT',?,?)",key,qty,"ORDER-"+id);
        });
        db.audit(user==null?null:user.id(),"CREATE","ORDER",id);
        db.event("ORDER_CREATED",table,id);
        cache.invalidate("menu");
        return load(id);
    }
    private void history(long id,String status,Row user){
        db.update("insert into order_status_history(order_item_id,status,changed_by) values(?,?,?)",id,status,user==null?null:user.id());
    }
    @PostMapping("/{id}/confirm") @Transactional
    Row confirm(@PathVariable long id){
        var u=access.staff();
        db.update("update orders set confirmed=true where id=?",id);
        var order=load(id);
        db.audit(u.id(),"CONFIRM","ORDER",id);
        db.event("ORDER_CONFIRMED",order.num("tableId"),id);
        return order;
    }
    record Change(@NotBlank String status,@NotNull @PositiveOrZero Integer version){}
    private static final List<String> FLOW=List.of("PENDING","PREPARING","READY","SERVED");
    @PatchMapping("/{id}/items/{itemId}/status") @Transactional
    Row progress(@PathVariable long id,@PathVariable long itemId,@RequestBody @Valid Change change){
        var u=access.kitchen();
        db.one("select id from orders where id=? for update",id);
        Row item=db.one("select * from order_items where id=? and order_id=?",itemId,id);
        check(FLOW.indexOf(change.status)==FLOW.indexOf(item.str("status"))+1,409,"Trạng thái đã thay đổi hoặc không đúng thứ tự.");
        check(db.update("""
            update order_items set status=?,version=version+1,
            kitchen_started_at=case when ?='PREPARING' then current_timestamp else kitchen_started_at end,
            kitchen_done_at=case when ?='READY' then current_timestamp else kitchen_done_at end
            where id=? and version=?
            """,change.status,change.status,change.status,itemId,change.version)==1,409,"Món vừa được cập nhật. Vui lòng tải lại.");
        history(itemId,change.status,u);
        String state=db.rows("select status from order_items where order_id=?",id).stream()
            .map(row->row.str("status")).min(Comparator.comparingInt(FLOW::indexOf)).orElseThrow();
        if("SERVED".equals(state) && db.find("select id from invoices where order_id=?",id)!=null) state="PAID";
        db.update("update orders set status=?,confirmed=true where id=?",state,id);
        var order=load(id);
        db.audit(u.id(),change.status,"ITEM",itemId);
        db.event("ORDER_ITEM_STATUS_CHANGED",order.num("tableId"),id);
        return order;
    }
}
