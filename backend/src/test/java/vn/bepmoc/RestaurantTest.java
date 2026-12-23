package vn.bepmoc;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
    "app.demo=true","app.redis=false","app.vnpay-code=TESTCODE","app.vnpay-secret=local-test-only","app.seed-password=BepMoc@123"})
@AutoConfigureMockMvc
class RestaurantTest {
    @Autowired MockMvc mvc;
    @Autowired Db db;
    @Autowired PaymentApi payments;
    String session(int n) throws Exception {
        return db.mapper.readTree(mvc.perform(get("/api/qr/BAN0"+n)).andReturn().getResponse().getContentAsByteArray()).get("sessionToken").asText();
    }
    int place(String token,int dish,int qty) throws Exception {
        return mvc.perform(post("/api/orders").header("X-Table-Token",token).contentType("application/json")
            .content(db.json(Map.of("items",List.of(Map.of("menuItemId",dish,"quantity",qty)),"voucherCode","MOC10"))))
            .andReturn().getResponse().getStatus();
    }
    long stock(int dish){return db.one("select stock_quantity from menu_items where id=?",dish).num("stockQuantity");}
    @Test void rollbackOnIngredientShortage() throws Exception {
        long before=stock(6);
        assertEquals(409,place(session(1),6,40));
        assertEquals(before,stock(6));
    }
    @Test void lastServing() throws Exception {
        db.update("update menu_items set stock_quantity=1 where id=2");
        var pool=Executors.newFixedThreadPool(2);
        try{
            var a=session(2);var b=session(3);
            List<Callable<Integer>> tasks=List.of(()->place(a,2,1),()->place(b,2,1));
            var results=pool.invokeAll(tasks);
            assertEquals(Set.of(200,409),Set.of(results.get(0).get(),results.get(1).get()));
            assertEquals(0,stock(2));
        }finally{pool.shutdownNow();}
    }
    @Test void roles() throws Exception {
        for(String role:List.of("admin","manager","staff","kitchen","customer")){
            var res=mvc.perform(post("/api/auth/login").contentType("application/json").content(db.json(Map.of("username",role,"password","BepMoc@123")))).andReturn().getResponse();
            String token="Bearer "+db.mapper.readTree(res.getContentAsByteArray()).get("token").asText();
            assertEquals(role.equals("admin")?200:403,mvc.perform(get("/api/admin/logs").header("Authorization",token)).andReturn().getResponse().getStatus());
            assertEquals(Set.of("admin","manager").contains(role)?200:403,mvc.perform(get("/api/inventory").header("Authorization",token)).andReturn().getResponse().getStatus());
        }
    }
    @Test void signedNotification() throws Exception {
        String token=session(4);
        assertEquals(200,place(token,1,2));
        var order=db.one("select o.* from orders o join table_sessions s on s.id=o.table_session_id where s.session_token=?",token);
        assertEquals(134136,order.num("finalAmount"));
        assertEquals(403,mvc.perform(get("/api/orders/"+order.id()).header("X-Table-Token",session(4))).andReturn().getResponse().getStatus());
        mvc.perform(post("/api/payments/create").header("X-Table-Token",token).contentType("application/json")
            .content(db.json(Map.of("orderId",order.id(),"method","VNPAY"))));
        String ref=db.one("select transaction_ref from payments where order_id=?",order.id()).str("transactionRef");
        var params=new HashMap<>(Map.of("vnp_TxnRef",ref,"vnp_Amount","13413600","vnp_ResponseCode","00","vnp_TransactionStatus","00","vnp_TmnCode","TESTCODE"));
        assertEquals("97",payments.callback(params).get("RspCode"));
        params.put("vnp_SecureHash",payments.sign(PaymentApi.sorted(params)));
        assertEquals("00",payments.callback(params).get("RspCode"));
        assertEquals("02",payments.callback(params).get("RspCode"));
        assertEquals(1,db.one("select count(*) as n from invoices where order_id=?",order.id()).num("n"));
    }
    @Test void bankTransferPageContainsVietQrAndActions() throws Exception {
        String token=session(5);
        assertEquals(200,place(token,1,1));
        var order=db.one("select o.* from orders o join table_sessions s on s.id=o.table_session_id where s.session_token=?",token);
        db.update("""
            update settings set sieuthicode_url='https://example.test/{TOKEN}',sieuthicode_token='secret',
            bank_account='0999999987654',bank_name='MBBank',bank_account_name='BEP MOC',bank_transfer_prefix='BEPMOC',
            sieuthicode_webhook_secret='webhook-test'
            where id=1
            """);
        var response=mvc.perform(post("/api/payments/create").header("X-Table-Token",token).contentType("application/json")
            .content(db.json(Map.of("orderId",order.id(),"method","BANK_TRANSFER")))).andReturn().getResponse();
        assertEquals(200,response.getStatus());
        String ref=db.one("select transaction_ref from payments where order_id=?",order.id()).str("transactionRef");
        String page=payments.bankPage(ref,false);
        assertTrue(page.contains("/api/payments/bank/"+ref+"/qr.png"));
        assertTrue(page.contains("data-copy=\"account\""));
        assertTrue(page.contains("id=\"retry\""));
        var png=payments.bankQr(ref).getBody();
        assertNotNull(png);
        assertArrayEquals(new byte[]{(byte)0x89,0x50,0x4e,0x47},Arrays.copyOf(png,4));
        var image=javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
        var bitmap=new com.google.zxing.BinaryBitmap(new com.google.zxing.common.HybridBinarizer(
            new com.google.zxing.client.j2se.BufferedImageLuminanceSource(image)));
        assertEquals(PaymentApi.vietQrPayload("970422","0999999987654",order.num("finalAmount"),"BEPMOC "+ref),
            new com.google.zxing.MultiFormatReader().decode(bitmap).getText());
        assertEquals("9C62",PaymentApi.crc16("00020101021238570010A000000727012700069704220113VQRQ00035mj8e0208QRIBFTTA5303704540450005802VN62230107NPS68690808NhatLinh6304"));
        JsonNode webhook=db.mapper.valueToTree(Map.of(
            "status","success","message","Thành công","transactions",List.of(Map.of(
                "transactionID","FT26357190088073","amount",order.num("finalAmount"),
                "description","CUSTOMER 163423458294-BEPMOC "+ref+"-CHUYEN TIEN",
                "transactionDate","23/12/2026 06:10:59","type","IN"))));
        var result=payments.webhook(webhook,Map.of("signature","webhook-test"));
        assertEquals(true,result.get("paid"));
        assertEquals(1,db.one("select count(*) n from invoices where order_id=?",order.id()).num("n"));
        var paidOrder=db.one("select status,confirmed from orders where id=?",order.id());
        assertEquals(true,paidOrder.get("confirmed"));
        assertEquals("PENDING",paidOrder.str("status"));
    }
}
