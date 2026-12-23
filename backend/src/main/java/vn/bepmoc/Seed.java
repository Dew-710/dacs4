package vn.bepmoc;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ApplicationArguments;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Component
class Seed implements ApplicationRunner {
    private final Db db;
    private final Access access;
    @Value("${app.seed-password}") String password;
    @Value("${app.demo}") boolean demo;
    Seed(Db db,Access access){this.db=db;this.access=access;}

    @Transactional
    public void run(ApplicationArguments args) {
        if(db.find("select id from settings where id=1")!=null) return;
        if(!demo && ("BepMoc@123".equals(password)||password.length()<12))
            throw new IllegalArgumentException("Cần đặt SEED_PASSWORD riêng, tối thiểu 12 ký tự");
        db.update("insert into settings(id,vat_rate) values (1,8)");
        for(String role:demo?List.of("ADMIN","STAFF","MANAGER","KITCHEN","CUSTOMER"):List.of("ADMIN")){
            String name=switch(role){
                case "ADMIN" -> "Quản trị viên";
                case "STAFF" -> "Minh Anh";
                case "MANAGER" -> "Bảo Ngọc";
                case "KITCHEN" -> "Bếp trưởng";
                default -> "Khách hàng";
            };
            db.update("insert into users(username,password_hash,role,full_name) values(?,?,?,?)",
                role.toLowerCase(Locale.ROOT),access.encoder.encode(password),role,name);
        }
        for(int i=1;i<=12;i++){
            String number="%02d".formatted(i);
            db.update("insert into dining_tables(table_number,zone,capacity,qr_code) values(?,?,?,?)",
                number,i<=6?"Tầng 1":i<=9?"Tầng 2":"Sân vườn",i%3==0?6:i%3==1?4:2,
                demo?"BAN"+number:UUID.randomUUID().toString());
        }
        if(!demo) return;
        db.update("insert into vouchers(code,discount_value,min_order,valid_to,usage_limit) values('MOC10',10,0,?,500)",LocalDate.now().plusYears(1));
        for(String name:List.of("Bún & phở","Khai vị","Món chính","Món chay","Đồ uống","Tráng miệng"))
            db.update("insert into categories(name) values(?)",name);
        String[] stock={"Thịt bò","Tôm sú","Thịt heo","Cá tươi","Gà ta","Mực ống","Đậu hũ","Rau củ","Cà phê","Trà xanh","Sữa tươi","Bún tươi"};
        for(int i=0;i<stock.length;i++)
            db.update("insert into ingredients(name,unit,stock_quantity,min_threshold) values(?,?,?,?)",stock[i],i==10?"ml":"g",i==5?2000:40000,2500);
        String dishes="""
            1|69000|Phở bò tái chín|Nước dùng ninh xương bò, bánh phở tươi, hành lá và rau thơm.|1|120
            2|49000|Gỏi cuốn tôm|Tôm hấp cuốn bánh tráng với rau giòn, chấm sốt đậu phộng.|2|90
            1|65000|Bún thịt nướng|Thịt heo nướng sả, bún tươi và nước mắm chua ngọt.|3|150
            3|99000|Cá kho tộ|Cá kho nước màu với gừng, tiêu và hành lá.|4|200
            2|59000|Gỏi gà xé phay|Gà xé trộn rau củ, rau thơm và nước mắm chanh.|5|130
            3|109000|Mực rang muối|Mực chiên giòn áo muối tiêu, ăn kèm chanh tươi.|6|160
            1|75000|Bún trộn tôm|Tôm, bún, rau củ và hành phi giòn thơm.|2|120
            4|55000|Đậu hũ xào hạt điều|Đậu hũ áp chảo, rau xanh và hạt điều rang.|7|200
            4|39000|Bánh mì chay|Bánh mì giòn kẹp đậu hũ và đồ chua.|7|70
            3|85000|Thịt kho tiêu|Thịt heo rim mềm cùng nước mắm và tiêu xay.|3|180
            3|139000|Cá chẽm hấp gừng|Cá hấp với gừng, hành và ớt tươi.|4|250
            4|45000|Rau củ chiên giòn|Rau theo mùa tẩm bột mỏng, chiên vàng giòn.|8|160
            5|35000|Cà phê sữa đá|Cà phê phin đậm vị, sữa đặc và đá viên.|9|25
            5|29000|Trà chanh|Trà ủ lạnh pha chanh tươi, thanh mát.|10|12
            6|29000|Bánh flan|Bánh trứng sữa mềm mịn phủ caramel.|11|70
            6|35000|Kem vani|Kem sữa thơm vị vani.|11|100
            """;
        int n=0;
        for(String line:dishes.lines().toList()){
            String[] c=line.split("[|]");
            db.update("insert into menu_items(category_id,price,name,description,image_url,stock_quantity) values(?,?,?,?,?,200)",
                Integer.parseInt(c[0]),Integer.parseInt(c[1]),c[2],c[3],"/assets/"+(++n)+".jpg");
            db.update("insert into menu_item_ingredients values(?,?,?)",n,Integer.parseInt(c[4]),Integer.parseInt(c[5]));
        }
        db.update("insert into menu_item_ingredients values(3,12,150),(7,12,150)");
        history();
        operations();
    }
    private void history(){
        Random rand=new Random(20240624);
        var menu=db.rows("select * from menu_items order by id");
        var customers=new ArrayList<Long>();
        String[][] people={{"nguyenminh","Nguyễn Minh Anh"},{"tranlinh","Trần Ngọc Linh"},{"lehoang","Lê Hoàng Nam"},{"phamthao","Phạm Thanh Thảo"},{"vothanh","Võ Đức Thành"},{"dangmai","Đặng Khánh Mai"},{"buiquan","Bùi Quốc Huy"},{"doanvy","Đoàn Hải Vy"},{"phanphuc","Phan Minh Phúc"},{"huynhchi","Huỳnh Gia Chi"},{"nguyenlong","Nguyễn Hoàng Long"},{"trinhyen","Trịnh Hải Yến"},{"luongkhanh","Lương Ngọc Khánh"},{"maihoa","Mai Thu Hòa"},{"taiduc","Tạ Minh Đức"},{"dinhngoc","Đinh Bảo Ngọc"},{"hoangson","Hoàng Tuấn Sơn"},{"duongmy","Dương Quỳnh My"}};
        for(String[] person:people)
            customers.add(db.insert("insert into users(username,password_hash,full_name,role,status) values(?, '!',?,'CUSTOMER','DISABLED')",person[0],person[1]));
        LocalDate today=LocalDate.now();
        for(int day=84;day>=1;day--){
            LocalDate date=today.minusDays(day);
            int weekday=date.getDayOfWeek().getValue();
            int count=weekday>=6?15+rand.nextInt(7):weekday==5?13+rand.nextInt(5):9+rand.nextInt(5);
            for(int j=0;j<count;j++){
                // Most visits cluster around lunch and dinner, with a smaller afternoon group.
                int hour=j<count*0.48?11+rand.nextInt(3):j<count*0.9?18+rand.nextInt(3):15+rand.nextInt(2);
                int minute=rand.nextInt(60);
                LocalDateTime at=date.atTime(hour,minute);
                long table=(j+day*3)%12+1;
                long session=db.insert("""
                    insert into table_sessions(table_id,session_token,started_at,expires_at,ended_at,status)
                    values(?,?,?,?,?,'CLOSED')
                    """,table,UUID.randomUUID().toString(),at.minusMinutes(8),at.plusMinutes(105),at.plusMinutes(78));
                long customer=customers.get(rand.nextInt(customers.size()));
                int lineCount=1+(rand.nextInt(100)<42?1:0)+(rand.nextInt(100)<18?1:0);
                var chosen=new LinkedHashSet<Integer>();
                while(chosen.size()<lineCount) chosen.add(pickMenu(rand,menu.size(),hour));
                long net=0;
                List<Integer> quantities=new ArrayList<>();
                for(int index:chosen){int quantity=rand.nextInt(100)<82?1:2;quantities.add(quantity);net+=menu.get(index).num("price")*quantity;}
                boolean voucher=rand.nextInt(100)<16;
                long discount=voucher?Math.round(net*0.10):0;
                long taxable=net-discount,vat=Math.round(taxable*0.08),finalAmount=taxable+vat;
                long order=db.insert("""
                    insert into orders(table_session_id,customer_id,status,confirmed,total_amount,vat_rate,vat_amount,voucher_code,discount_amount,final_amount,created_at)
                    values(?,?,'PAID',true,?,8,?,?,?, ?,?)
                    """,session,customer,net,vat,voucher?"MOC10":"",discount,finalAmount,at);
                int q=0;
                for(int index:chosen){var dish=menu.get(index);int quantity=quantities.get(q++);
                    db.update("insert into order_items(order_id,menu_item_id,name,quantity,unit_price,status,kitchen_started_at,kitchen_done_at) values(?,?,?,?,?,'SERVED',?,?)",
                        order,dish.id(),dish.str("name"),quantity,dish.num("price"),at.plusMinutes(5),at.plusMinutes(25));
                }
                if(voucher)db.update("update vouchers set used=used+1 where code='MOC10'");
                String method=rand.nextInt(100)<62?"DEMO":rand.nextInt(2)==0?"BANK_TRANSFER":"VNPAY";
                db.update("insert into payments(order_id,method,amount,status,transaction_ref,created_at,paid_at) values(?,?,?,'PAID',?,?,?)",order,method,finalAmount,"DEMO-"+order,at.plusMinutes(32),at.plusMinutes(32));
                db.update("insert into invoices(order_id,invoice_number,vat_amount,total,issued_at) values(?,?,?,?,?)",order,"BM-"+order,vat,finalAmount,at.plusMinutes(32));
            }
        }
    }
    private int pickMenu(Random rand,int size,int hour){
        // Drinks and desserts sell more after lunch; noodle and main dishes dominate meals.
        int roll=rand.nextInt(100);
        if(roll<18)return 12+rand.nextInt(Math.min(4,size-12));
        if(hour>=14&&roll<30)return 14+rand.nextInt(Math.min(2,size-14));
        return rand.nextInt(Math.min(12,size));
    }
    private void operations(){
        LocalDate today=LocalDate.now();
        String[][] bookings={{"Nguyễn Thùy Dung","0903123456","Hẹn nhóm sinh nhật"},{"Lê Quốc Bảo","0918456789","Bàn gần cửa sổ"},{"Phạm Gia Hân","0987123456","Có trẻ em"},{"Trần Minh Khoa","0934567890","Khách công ty"}};
        for(int i=0;i<bookings.length;i++)
            db.update("insert into bookings(table_id,customer_name,phone,booking_time,party_size,status) values(?,?,?,?,?,'BOOKED')",
                i+1,bookings[i][0],bookings[i][1],today.plusDays(i+1).atTime(i<2?18:19,30),i<2?4+i:6+i);
        db.update("insert into service_requests(table_id,note,created_at,resolved) values(?,?,?,false)",3,"Xin thêm chén và đũa",LocalDateTime.now().minusMinutes(4));
        db.update("insert into service_requests(table_id,note,created_at,resolved) values(?,?,?,false)",8,"Khách cần gọi nhân viên thanh toán",LocalDateTime.now().minusMinutes(11));
        db.update("insert into service_requests(table_id,note,created_at,resolved) values(?,?,?,true)",5,"Đã bổ sung khăn giấy",LocalDateTime.now().minusHours(2));
        db.update("insert into inventory_transactions(ingredient_id,type,quantity,reference,created_at) values(1,'IN',25000,'NHAP-DEM01',?)",LocalDateTime.now().minusDays(1));
        db.update("insert into inventory_transactions(ingredient_id,type,quantity,reference,created_at) values(2,'IN',12000,'NHAP-DEM02',?)",LocalDateTime.now().minusDays(2));
    }
}
