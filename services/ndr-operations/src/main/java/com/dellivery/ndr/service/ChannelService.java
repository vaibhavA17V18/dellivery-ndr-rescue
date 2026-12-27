package com.dellivery.ndr.service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import java.util.*;
@Service
public class ChannelService {
    private final String metaToken,phoneId,metaVersion,allow,exotelAccount,exotelKey,exotelToken,exotelHost,exotelCaller,exotelFlow;
    private final String metaTemplate,metaLanguage,anomalyTemplate,anomalyLanguage;
    private final RestClient http=boundedClient();
    private static RestClient boundedClient(){
        var factory=new org.springframework.http.client.SimpleClientHttpRequestFactory();factory.setConnectTimeout(java.time.Duration.ofSeconds(5));factory.setReadTimeout(java.time.Duration.ofSeconds(10));
        return RestClient.builder().requestFactory(factory).build();
    }
    public ChannelService(@Value("${META_TOKEN:}")String metaToken,@Value("${META_PHONE_ID:}")String phoneId,
      @Value("${META_API_VERSION:}")String metaVersion,@Value("${CHANNEL_TEST_ALLOWLIST:}")String allow,
      @Value("${EXOTEL_ACCOUNT:}")String exotelAccount,@Value("${EXOTEL_KEY:}")String exotelKey,
      @Value("${EXOTEL_TOKEN:}")String exotelToken,@Value("${EXOTEL_HOST:api.exotel.com}")String exotelHost,
      @Value("${EXOTEL_CALLER:}")String exotelCaller,@Value("${EXOTEL_FLOW_URL:}")String exotelFlow,
      @Value("${META_TEMPLATE_NAME:}")String metaTemplate,@Value("${META_TEMPLATE_LANGUAGE:en_US}")String metaLanguage,
      @Value("${META_ANOMALY_TEMPLATE_NAME:}")String anomalyTemplate,@Value("${META_ANOMALY_TEMPLATE_LANGUAGE:en_US}")String anomalyLanguage){
      this.anomalyTemplate=anomalyTemplate;this.anomalyLanguage=anomalyLanguage;this.metaTemplate=metaTemplate;this.metaLanguage=metaLanguage;this.metaToken=metaToken;this.phoneId=phoneId;this.metaVersion=metaVersion;this.allow=allow;this.exotelAccount=exotelAccount;
      this.exotelKey=exotelKey;this.exotelToken=exotelToken;this.exotelHost=exotelHost;this.exotelCaller=exotelCaller;this.exotelFlow=exotelFlow;
    }
    public boolean allowed(String phone){String normalized=phone.replaceAll("[^0-9]","");return Arrays.stream(allow.split(",")).map(s->s.replaceAll("[^0-9]","")).anyMatch(s->!s.isBlank()&&s.equals(normalized));}
    public boolean meta(String phone,String text){
      if(!allowed(phone)||metaToken.isBlank()||phoneId.isBlank()||metaVersion.isBlank())return false;
      try{http.post().uri("https://graph.facebook.com/{version}/{phone}/messages",metaVersion,phoneId)
       .headers(h->h.setBearerAuth(metaToken)).contentType(MediaType.APPLICATION_JSON)
       .body(Map.of("messaging_product","whatsapp","to",phone.replaceAll("[^0-9]",""),"type","text","text",Map.of("body",text))).retrieve().toBodilessEntity();return true;}
      catch(Exception e){return false;}
    }
    public boolean metaProposal(String phone,String text,UUID conversation,String revision){
      if(!allowed(phone)||metaToken.isBlank()||phoneId.isBlank()||metaVersion.isBlank())return false;
      // Never truncate a proposed address: fall back to the full plain-text summary.
      if(text.length()>1024)return meta(phone,text);
      try{
        var buttons=List.of(
          Map.of("type","reply","reply",Map.of("id",com.dellivery.ndr.actions.ConfirmationButton.id(conversation,revision,true),"title","Yes")),
          Map.of("type","reply","reply",Map.of("id",com.dellivery.ndr.actions.ConfirmationButton.id(conversation,revision,false),"title","No")));
        http.post().uri("https://graph.facebook.com/{version}/{phone}/messages",metaVersion,phoneId)
          .headers(h->h.setBearerAuth(metaToken)).contentType(MediaType.APPLICATION_JSON)
          .body(Map.of("messaging_product","whatsapp","to",phone.replaceAll("[^0-9]",""),"type","interactive",
            "interactive",Map.of("type","button","body",Map.of("text",text),"action",Map.of("buttons",buttons))))
          .retrieve().toBodilessEntity();return true;
      }catch(Exception e){return false;}
    }
    public boolean voice(String phone){
        return allowed(phone)&&new com.dellivery.ndr.voice.ExotelClient(exotelAccount,exotelKey,exotelToken,exotelHost,exotelCaller,exotelFlow).voice(phone);
    }
    public List<String> testRecipients(){
        return Arrays.stream(allow.split(",")).map(s->s.replaceAll("[^0-9]",""))
            .filter(s->s.matches("[1-9][0-9]{7,14}")).distinct().limit(10).toList();
    }
    public boolean startConfigured(){return !metaTemplate.isBlank()&&!metaToken.isBlank()&&!phoneId.isBlank()&&!metaVersion.isBlank();}
    public boolean anomalyConfigured(){return !anomalyTemplate.isBlank()&&!metaToken.isBlank()&&!phoneId.isBlank()&&!metaVersion.isBlank();}
    public boolean anomalyTemplate(String phone){return template(phone,anomalyTemplate,anomalyLanguage);}
    public boolean startTemplate(String phone){return template(phone,metaTemplate,metaLanguage);}
    private boolean template(String phone,String name,String language){
      if(!allowed(phone)||metaToken.isBlank()||phoneId.isBlank()||metaVersion.isBlank()||name.isBlank())return false;
      try{http.post().uri("https://graph.facebook.com/{version}/{phone}/messages",metaVersion,phoneId)
       .headers(h->h.setBearerAuth(metaToken)).contentType(MediaType.APPLICATION_JSON)
       .body(Map.of("messaging_product","whatsapp","to",phone.replaceAll("[^0-9]",""),"type","template","template",Map.of("name",name,"language",Map.of("code",language))))
       .retrieve().toBodilessEntity();return true;}
      catch(Exception e){return false;}
    }
}
