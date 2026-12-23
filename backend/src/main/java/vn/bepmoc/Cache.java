package vn.bepmoc;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.transaction.support.*;

@Component
class Cache {
    final StringRedisTemplate redis;
    final boolean enabled;
    private final ConcurrentHashMap<String,AtomicInteger> counters=new ConcurrentHashMap<>();
    Cache(StringRedisTemplate redis,@Value("${app.redis}") boolean enabled){
        this.redis=redis; this.enabled=enabled;
    }
    String get(String key){
        if(enabled) try { return redis.opsForValue().get("bm:"+key); } catch(Exception ignored){}
        return null;
    }
    void set(String key,String value,int seconds){
        if(enabled) try { redis.opsForValue().set("bm:"+key,value,Duration.ofSeconds(seconds)); } catch(Exception ignored){}
    }
    void invalidate(String... keys){
        if(!enabled) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            public void afterCommit(){
                for(String key:keys) try { redis.delete("bm:"+key); } catch(Exception ignored){}
            }
        });
    }
    void limit(String key,int max){
        String minute=Long.toString(System.currentTimeMillis()/60000);
        String id="bm:"+minute+":"+key;
        Long count=null;
        if(enabled) try {
            count=redis.opsForValue().increment(id);
            if(count==1) redis.expire(id,Duration.ofSeconds(65));
        } catch(Exception ignored){}
        if(count==null){
            counters.keySet().removeIf(k->!k.startsWith("bm:"+minute+":"));
            count=(long)counters.computeIfAbsent(id,k->new AtomicInteger()).incrementAndGet();
        }
        Db.check(count<=max,429,"Có quá nhiều yêu cầu. Vui lòng thử lại sau một phút.");
    }
}
