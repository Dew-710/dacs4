package vn.bepmoc;

import org.springframework.context.annotation.*;
import org.springframework.messaging.*;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.simp.config.*;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.support.*;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import java.nio.charset.StandardCharsets;
import static vn.bepmoc.Db.check;

@Configuration
@EnableWebSocketMessageBroker
class Realtime implements WebSocketMessageBrokerConfigurer,ChannelInterceptor {
    private final Access access;
    private final Db db;
    Realtime(Access access,Db db){this.access=access;this.db=db;}
    public void registerStompEndpoints(StompEndpointRegistry registry){
        registry.addEndpoint("/ws");
        registry.setPreserveReceiveOrder(true);
    }
    public void configureMessageBroker(MessageBrokerRegistry registry){
        registry.enableSimpleBroker("/topic");
        registry.setPreservePublishOrder(true);
    }
    public void configureClientInboundChannel(ChannelRegistration registration){registration.interceptors(this);}
    public Message<?> preSend(Message<?> message,MessageChannel channel){
        var h=MessageHeaderAccessor.getAccessor(message,StompHeaderAccessor.class);
        if(h==null||h.getCommand()==null) return message;
        var attrs=h.getSessionAttributes();
        switch(h.getCommand()){
            case CONNECT,STOMP -> {
                String jwt=h.getFirstNativeHeader("Authorization"),session=h.getFirstNativeHeader("X-Table-Token");
                if(jwt!=null){access.authenticate(jwt);attrs.put("jwt",jwt);}
                if(session!=null) attrs.put("session",session);
            }
            case SUBSCRIBE -> {
                var u=access.authenticate((String)attrs.get("jwt"));
                String token=(String)attrs.get("session"), dest=h.getDestination();
                boolean ok=false;
                if("/topic/kds/1".equals(dest)) ok=Access.is(u,"STAFF","KITCHEN","ADMIN","MANAGER");
                else if(dest!=null && dest.matches("/topic/(order|table)/[0-9]{1,18}")){
                    long id=Long.parseLong(dest.substring(dest.lastIndexOf('/')+1));
                    ok=dest.startsWith("/topic/order/")?access.owns(id,u,token):
                        Access.is(u,"ADMIN","STAFF","MANAGER")||db.find("select id from table_sessions where session_token=? and table_id=? and status='OPEN' and expires_at>current_timestamp",token,id)!=null;
                }
                check(ok,403,"Không được đăng ký kênh này.");
            }
            case DISCONNECT,UNSUBSCRIBE -> {}
            default -> throw new IllegalArgumentException("Chỉ hỗ trợ nhận thông báo");
        }
        return message;
    }
}

@Component
class Outbox {
    private final Db db;
    private final Cache cache;
    private final SimpMessagingTemplate broker;
    private static final String CHANNEL="bepmoc.live";
    Outbox(Db db,Cache cache,SimpMessagingTemplate broker){
        this.db=db; this.cache=cache; this.broker=broker;
    }
    @Bean @ConditionalOnProperty(name="app.redis",havingValue="true")
    RedisMessageListenerContainer fanout(RedisConnectionFactory factory){
        var listener=new RedisMessageListenerContainer();
        listener.setConnectionFactory(factory);
        listener.addMessageListener((msg,pattern)->broadcast(new String(msg.getBody(),StandardCharsets.UTF_8)),new ChannelTopic(CHANNEL));
        return listener;
    }
    @Scheduled(fixedDelayString="${app.outbox-interval:120}") @Transactional
    public void publish(){
        var batch=db.rows("select * from realtime_outbox where status='PENDING' order by id limit 64 for update skip locked");
        for(Row e:batch){
            try{
                String payload=e.str("payload");
                if(cache.enabled){
                    if(cache.redis.convertAndSend(CHANNEL,payload)==0) throw new IllegalStateException("Redis chưa có subscriber");
                }else broadcast(payload);
            }catch(Exception ex){
                db.update("update realtime_outbox set attempts=attempts+1 where id=?",e.id());
                org.slf4j.LoggerFactory.getLogger(Outbox.class).warn("Outbox {} sẽ thử lại: {}",e.id(),ex.getMessage());
                break;
            }
            db.update("update realtime_outbox set status='PUBLISHED',published_at=current_timestamp where id=?",e.id());
        }
    }
    private void broadcast(String payload){
        try{
            var event=db.mapper.readTree(payload);
            long order=event.path("orderId").asLong(),table=event.path("tableId").asLong();
            broker.convertAndSend("/topic/kds/1",payload);
            if(order!=0)broker.convertAndSend("/topic/order/"+order,payload);
            if(table!=0 && order==0)broker.convertAndSend("/topic/table/"+table,payload);
        }catch(java.io.IOException ex){throw new IllegalArgumentException(ex);}
    }
}
