import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.regex.Pattern;

// Запускается командой java Demo.java из корня проекта.
public class Demo {
    static final HttpClient client = HttpClient.newHttpClient();

    static String call(int port, String path, String data, int code, String expected) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path))
            .timeout(Duration.ofSeconds(15));
        if (data != null) request.header("Content-Type","application/json")
            .POST(HttpRequest.BodyPublishers.ofString(data));
        var response = client.send(request.build(),HttpResponse.BodyHandlers.ofString());
        String body = response.body();
        if (response.statusCode()!=code || !body.contains(expected))
            throw new AssertionError(path+" -> "+response.statusCode()+" "+body);
        System.out.println("OK "+code+" "+path+" "+expected);
        return body;
    }

    static String create(int qty, int code) throws Exception {
        String body = call(8080,"/orders","{\"request_id\":\"demo-"+qty+"\",\"qty\":"+qty+"}",code,"draft");
        var match = Pattern.compile("\"order_id\":\"([a-f0-9-]+)\"").matcher(body);
        if (!match.find()) throw new AssertionError(body);
        return "/orders/"+match.group(1);
    }

    static void stock(int qty) throws Exception {
        call(8081,"/stock",null,200,"\"available\":"+qty);
    }

    public static void main(String[] args) throws Exception {
        stock(3);
        call(8080,"/orders","{\"request_id\":\"invalid\",\"qty\":0}",422,"message");
        String draft = create(1,201);
        if (!draft.equals(create(1,200))) throw new AssertionError("Duplicate");
        call(8080,"/orders","{\"request_id\":\"demo-1\",\"qty\":2}",409,"message");
        call(8080,draft+"/cancel","",200,"customer_cancelled");
        call(8080,create(4,201)+"/confirm","",200,"out_of_stock");
        call(8082,"/payments",null,200,"[]");
        call(8080,create(3,201)+"/confirm","",200,"payment_declined");
        stock(3);
        String order = create(2,201);
        call(8080,order+"/confirm","",200,"paid");
        String payments = call(8082,"/payments",null,200,"succeeded");
        String notices = call(8083,"/messages",null,200,"paid");
        call(8080,order+"/confirm","",200,"paid");
        stock(1);
        call(8082,"/payments",null,200,payments);
        call(8083,"/messages",null,200,notices);
        call(8080,order+"/cancel","",409,"message");
        call(8080,order,null,200,"25000");
        call(8080,"/orders?status=paid&page=0&size=1",null,200,order.substring(8));
        System.out.println("PASS");
    }
}
