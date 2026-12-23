package vn.bepmoc;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.JdbcUtils;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.sql.Timestamp;
import java.util.*;

class Row extends LinkedHashMap<String,Object> {
    String str(String field) { return (String) get(field); }
    long num(String field) { return ((Number)get(field)).longValue(); }
    long id() { return num("id"); }
}

@Component
class Db {
    final JdbcTemplate sql;
    final ObjectMapper mapper;
    Db(JdbcTemplate sql, ObjectMapper mapper) { this.sql=sql; this.mapper=mapper; }

    List<Row> rows(String query,Object... args) {
        return sql.query(query,(rs,n)->{
            var m=rs.getMetaData();
            Row row=new Row();
            for(int i=1;i<=m.getColumnCount();i++){
                String key=JdbcUtils.convertUnderscoreNameToPropertyName(m.getColumnLabel(i));
                Object value=rs.getObject(i);
                if(value instanceof Timestamp t) value=t.toLocalDateTime();
                if(value instanceof java.sql.Date d) value=d.toLocalDate();
                row.put(key,value);
            }
            return row;
        },args);
    }
    Row find(String query,Object... args) {
        var result=rows(query,args);
        return result.isEmpty()? null:result.get(0);
    }
    Row one(String query,Object... args) {
        var result=find(query,args);
        check(result!=null,404,"Không tìm thấy dữ liệu.");
        return result;
    }
    int update(String query,Object... args) { return sql.update(query,args); }
    long insert(String query,Object... args) {
        var keys=new GeneratedKeyHolder();
        sql.update(c->{
            var s=c.prepareStatement(query,new String[]{"id"});
            for(int i=0;i<args.length;i++) s.setObject(i+1,args[i]);
            return s;
        },keys);
        return keys.getKey().longValue();
    }
    void audit(Long uid,String action,String entity,long id){
        update("insert into audit_logs(user_id,action,entity,entity_id) values(?,?,?,?)",uid,action,entity,id);
    }
    String json(Object obj){
        try {return mapper.writeValueAsString(obj);}
        catch(Exception e){throw new IllegalArgumentException(e);}
    }
    void event(String type,long tableId,long orderId){
        update("insert into realtime_outbox(event_type,payload) values(?,?)",type,
            json(Map.of("type",type,"tableId",tableId,"orderId",orderId)));
    }
    static void check(boolean condition,int status,String message){
        if(!condition) throw new ResponseStatusException(HttpStatus.valueOf(status),message);
    }
}
