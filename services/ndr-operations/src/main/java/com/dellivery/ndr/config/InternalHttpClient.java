package com.dellivery.ndr.config;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import java.time.Duration;
public final class InternalHttpClient {
    private InternalHttpClient(){}
    public static RestClient create(String url,String token,Duration timeout){
        var f=new SimpleClientHttpRequestFactory();f.setConnectTimeout(Duration.ofSeconds(5));f.setReadTimeout(timeout);
        return RestClient.builder().baseUrl(url).requestFactory(f).defaultHeader("X-Internal-Token",token).build();
    }
}
