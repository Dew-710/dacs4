package vn.bepmoc;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.*;
import static vn.bepmoc.Db.check;

@Component
class Access {
    final BCryptPasswordEncoder encoder=new BCryptPasswordEncoder();
    private final Algorithm algorithm;
    private final Db db;
    private final HttpServletRequest request;
    Access(Db db,HttpServletRequest request,@Value("${app.jwt-secret}") String secret,
           @Value("${app.demo}") boolean demo){
        this.db=db; this.request=request;
        if(secret.isBlank() && demo) secret=UUID.randomUUID().toString();
        if(secret.length()<32) throw new IllegalStateException("JWT_SECRET cần tối thiểu 32 ký tự");
        algorithm=Algorithm.HMAC256(secret);
    }
    String issue(Row user){
        return JWT.create().withIssuer("bepmoc").withSubject(""+user.id())
            .withClaim("ver",(int)user.num("tokenVersion"))
            .withExpiresAt(Instant.now().plusSeconds(28800)).sign(algorithm);
    }
    Row authenticate(String header){
        if(header==null||header.isBlank()) return null;
        try{
            var token=JWT.require(algorithm).withIssuer("bepmoc").build().verify(header.replaceFirst("^Bearer ",""));
            Row user=db.find("select id,role from users where id=? and token_version=? and status='ACTIVE'",
                Long.valueOf(token.getSubject()),token.getClaim("ver").asInt());
            check(user!=null,401,"Tài khoản đã thay đổi. Hãy đăng nhập lại.");
            return user;
        }catch(JWTVerificationException|NumberFormatException e){
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED,"Phiên đăng nhập hết hạn.");
        }
    }
    Row user(){ return authenticate(request.getHeader("Authorization")); }
    String sessionToken(){ return request.getHeader("X-Table-Token"); }
    static boolean is(Row user,String... roles){
        return user!=null && Arrays.asList(roles).contains(user.str("role"));
    }
    Row require(String... roles){
        Row user=user();
        check(user!=null,401,"Cần đăng nhập.");
        check(is(user,roles),403,"Bạn không có quyền thực hiện thao tác này.");
        return user;
    }
    Row staff(){ return require("STAFF","MANAGER","ADMIN"); }
    Row manager(){ return require("MANAGER","ADMIN"); }
    Row kitchen(){ return require("KITCHEN","STAFF","MANAGER","ADMIN"); }
    boolean owns(long id,Row user,String session){
        if(is(user,"STAFF","KITCHEN","MANAGER","ADMIN")) return true;
        return db.find("""
            select o.id from orders o join table_sessions s on o.table_session_id=s.id
            where o.id=? and (o.customer_id=? or (o.customer_id is null and s.session_token=?))
            """,id,user==null? -1:user.id(),session)!=null;
    }
    void order(long id){ check(owns(id,user(),sessionToken()),403,"Đơn hàng thuộc phiên khác."); }
}
