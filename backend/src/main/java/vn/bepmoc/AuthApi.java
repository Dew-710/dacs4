package vn.bepmoc;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import static vn.bepmoc.Db.check;

@RestController
@RequestMapping("/api/auth")
class AuthApi {
    private final Access access;
    private final Db db;
    private final Cache cache;
    AuthApi(Access access,Db db,Cache cache){this.access=access;this.db=db;this.cache=cache;}
    record Login(@NotBlank String username,@NotBlank @Size(max=64) String password){}
    record Signup(@NotNull @Pattern(regexp="[a-zA-Z0-9._-]{3,48}") String username,
        @NotBlank @Size(min=8,max=64) String password,@NotBlank @Size(max=120) String fullName){}

    @PostMapping("/login")
    Row login(@Valid @RequestBody Login login,HttpServletRequest request){
        cache.limit("login:"+request.getRemoteAddr(),60);
        Row user=db.find("select * from users where username=?",login.username().toLowerCase(Locale.ROOT));
        check(user!=null && access.encoder.matches(login.password(),user.str("passwordHash"))
            && "ACTIVE".equals(user.str("status")),401,"Tài khoản hoặc mật khẩu không đúng.");
        return result(user);
    }
    @Transactional
    @PostMapping("/register")
    Row register(@Valid @RequestBody Signup form,HttpServletRequest request){
        cache.limit("signup:"+request.getRemoteAddr(),20);
        long id=db.insert("insert into users(username,password_hash,full_name,role) values(?,?,?,'CUSTOMER')",
            form.username().toLowerCase(Locale.ROOT),access.encoder.encode(form.password()),form.fullName().strip());
        return result(db.one("select * from users where id=?",id));
    }
    private Row result(Row user){
        String token=access.issue(user);
        user.keySet().retainAll(Set.of("id","username","role","fullName"));
        user.put("token",token);
        return user;
    }
}
