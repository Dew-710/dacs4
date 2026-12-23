package vn.bepmoc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;
import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api")
class AiApi {
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();
    @Value("${app.ai}") String url;
    private final Db db;
    private final Cache cache;
    private final Access access;
    private final TransactionTemplate tx;
    AiApi(Db db,Cache cache,Access access,TransactionTemplate tx){this.db=db;this.cache=cache;this.access=access;this.tx=tx;}

    private ObjectNode call(String path,Object body){
        try{
            var request=HttpRequest.newBuilder(URI.create(url+path)).timeout(Duration.ofSeconds(4));
            if(body!=null)request.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(db.json(body)));
            var res=client.send(request.build(),HttpResponse.BodyHandlers.ofString());
            if(res.statusCode()==200)return (ObjectNode)db.mapper.readTree(res.body());
        }catch(InterruptedException e){Thread.currentThread().interrupt();}
        catch(java.io.IOException e){org.slf4j.LoggerFactory.getLogger(AiApi.class).warn("AI: {}",e.getMessage());}
        return null;
    }
    JsonNode health(){return call("/health",null);}
    private ObjectNode cached(String key){
        try{
            String response=cache.get(key);
            if(response!=null)return (ObjectNode)db.mapper.readTree(response);
        }catch(java.io.IOException ignored){}
        return null;
    }
    record Context(List<Long> viewed){}
    record Request(Context context){}
    @PostMapping("/ai/recommend")
    ObjectNode recommend(@RequestBody Request form){
        var user=access.user();
        Long customer=Access.is(user,"CUSTOMER")?user.id():null;
        List<Long> viewed=form.context==null||form.context.viewed==null?List.of():form.context.viewed;
        Db.check(viewed.size()<=100,400,"Lịch sử xem quá dài.");
        var context=Map.of("viewed",viewed);
        var menu=db.rows("""
            select m.id,m.name,m.price,c.name as category from menu_items m join categories c on c.id=m.category_id
            where m.status='AVAILABLE' and m.stock_quantity>0 order by m.id
            """);
        String key="rec:"+customer+":"+viewed+":"+menu.hashCode();
        ObjectNode result=cached(key);
        if(result==null){
            var body=new HashMap<String,Object>();
            body.put("customerId",customer);body.put("context",context);body.put("menu",menu);
            body.put("history",db.rows("""
                select o.customer_id,oi.order_id,oi.menu_item_id,oi.quantity from order_items oi
                join orders o on oi.order_id=o.id order by o.id desc limit 4000
                """));
            result=call("/recommend",body);
            if(result==null){
                result=db.mapper.createObjectNode().put("modelVersion","popular-fallback");
                result.set("items",db.mapper.valueToTree(db.rows("""
                    select m.id as menu_item_id,coalesce(sum(i.quantity),0) as score from menu_items m
                    left join order_items i on m.id=i.menu_item_id where m.status='AVAILABLE' and m.stock_quantity>0
                    group by m.id order by score desc limit 4
                    """)));
            }
            cache.set(key,db.json(result),60);
        }
        for(JsonNode item:result.path("items")){
            db.update("insert into recommendation_logs(customer_id,menu_item_id,score,context,model_version) values(?,?,?,?,?)",
                customer,item.path("menuItemId").asLong(),item.path("score").asDouble(),db.json(context),result.path("modelVersion").asText());
        }
        return result;
    }
    @GetMapping("/admin/forecast")
    ObjectNode forecast(){
        access.manager();
        String key="forecast:"+LocalDate.now();
        ObjectNode result=cached(key);
        if(result==null){
            var prediction=call("/forecast",Map.of("days",7,"series",series()));
            Db.check(prediction!=null,503,"Chưa kết nối được dịch vụ dự báo.");
            tx.executeWithoutResult(status->store(prediction));
            cache.set(key,db.json(prediction),3600);
            result=prediction;
        }
        result.set("recommendations",db.mapper.valueToTree(db.rows("""
            select m.name,count(*) as count,avg(r.score) as score from recommendation_logs r
            join menu_items m on r.menu_item_id=m.id group by m.name order by count desc limit 8
            """)));
        return result;
    }
    private record Day(LocalDate date,long revenue, Map<Long,Long> items,Map<Long,Double> ingredients){}
    private Collection<Day> series(){
        LocalDate start=LocalDate.now().minusDays(84);
        var days=new TreeMap<LocalDate,Day>();
        for(int i=0;i<84;i++){
            var date=start.plusDays(i);
            days.put(date,new Day(date,0,new TreeMap<>(),new TreeMap<>()));
        }
        for(var r:db.rows("""
            select cast(issued_at as date) as dt,sum(total) as revenue from invoices
            where issued_at>=? and issued_at<? group by cast(issued_at as date)
            """,start.atStartOfDay(),LocalDate.now().atStartOfDay())){
            var date=(LocalDate)r.get("dt");
            days.put(date,new Day(date,r.num("revenue"),new TreeMap<>(),new TreeMap<>()));
        }
        var recipes=db.rows("select * from menu_item_ingredients");
        for(var r:db.rows("""
            select cast(i.issued_at as date) as dt,oi.menu_item_id,sum(oi.quantity) as qty
            from invoices i join order_items oi on i.order_id=oi.order_id
            where i.issued_at>=? and i.issued_at<? group by cast(i.issued_at as date),oi.menu_item_id
            """,start.atStartOfDay(),LocalDate.now().atStartOfDay())){
            Day day=days.get(r.get("dt"));
            day.items.put(r.num("menuItemId"),r.num("qty"));
            for(var recipe:recipes)if(recipe.num("menuItemId")==r.num("menuItemId"))
                day.ingredients.merge(recipe.num("ingredientId"),r.num("qty")*((Number)recipe.get("quantity")).doubleValue(),Double::sum);
        }
        return days.values();
    }
    private void store(JsonNode result){
        String version=result.path("modelVersion").asText();
        var rows=new ArrayList<Object[]>();
        for(var day:result.path("forecast")){
            var date=LocalDate.parse(day.path("date").asText());
            rows.add(new Object[]{"revenue",null,date,day.path("revenue").asDouble(),version});
            for(String kind:List.of("items","ingredients"))day.path(kind).fields().forEachRemaining(entry->
                rows.add(new Object[]{kind,Long.parseLong(entry.getKey()),date,entry.getValue().asDouble(),version}));
        }
        db.sql.batchUpdate("insert into forecast_results(forecast_type,target_id,forecast_date,predicted_value,model_version) values(?,?,?,?,?)",rows);
    }
}
