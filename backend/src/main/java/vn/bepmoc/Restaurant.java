package vn.bepmoc;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import java.util.TimeZone;

@SpringBootApplication
@EnableScheduling
@Controller
public class Restaurant {
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"));
        SpringApplication.run(Restaurant.class, args);
    }

    @GetMapping({"/ops", "/ops/"})
    String operations() { return "forward:/ops/index.html"; }
}
