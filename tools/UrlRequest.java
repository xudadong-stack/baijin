import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public class UrlRequest {
    public static void main(String[] args) throws Exception {
        // 用本机服务验证接口是否拒绝无效的排序方向。
        String url = "http://127.0.0.1:8765/api/items";
        String body = """
                {
                  "sortField": "predictQuantity",
                  "sortOrder": "invalid"
                }
                """;

        Duration timeout = Duration.ofSeconds(30);
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(timeout)
                .header("Content-Type", "application/json; charset=utf-8")
                .header("User-Agent", "Mozilla/4.0 (compatible; MSIE 8.0; Windows NT 6.0; Trident/4.0)")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> response = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .build()
                .send(request, HttpResponse.BodyHandlers.ofString());
        System.out.println(response.body());
        if (response.statusCode() != 400) {
            throw new IllegalStateException("预期 HTTP 400，实际收到 HTTP " + response.statusCode());
        }
    }
}
