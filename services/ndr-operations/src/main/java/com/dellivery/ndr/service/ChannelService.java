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
    private final String metaTemplate,metaLanguage;
    private final RestClient http=RestClient.create();
    public ChannelService(@Value("${META_TOKEN:}")String metaToken,@Value("${META_PHONE_ID:}")String phoneId,
      @Value("${META_API_VERSION:}")String metaVersion,@Value("${CHANNEL_TEST_ALLOWLIST:}")String allow,
      @Value("${EXOTEL_ACCOUNT:}")String exotelAccount,@Value("${EXOTEL_KEY:}")String exotelKey,
      @Value("${EXOTEL_TOKEN:}")String exotelToken,@Value("${EXOTEL_HOST:api.exotel.com}")String exotelHost,
      @Value("${EXOTEL_CALLER:}")String exotelCaller,@Value("${EXOTEL_FLOW_URL:}")String exotelFlow,
      @Value("${META_TEMPLATE_NAME:}")String metaTemplate,@Value("${META_TEMPLATE_LANGUAGE:en_US}")String metaLanguage){
      this.metaTemplate=metaTemplate;this.metaLanguage=metaLanguage;this.metaToken=metaToken;this.phoneId=phoneId;this.metaVersion=metaVersion;this.allow=allow;this.exotelAccount=exotelAccount;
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
    public boolean voice(String phone){
        return allowed(phone)&&new com.dellivery.ndr.voice.ExotelClient(exotelAccount,exotelKey,exotelToken,exotelHost,exotelCaller,exotelFlow).voice(phone);
    }
    public boolean startTemplate(String phone){
      if(!allowed(phone)||metaToken.isBlank()||phoneId.isBlank()||metaVersion.isBlank()||metaTemplate.isBlank())return false;
      try{http.post().uri("https://graph.facebook.com/{version}/{phone}/messages",metaVersion,phoneId)
       .headers(h->h.setBearerAuth(metaToken)).contentType(MediaType.APPLICATION_JSON)
       .body(Map.of("messaging_product","whatsapp","to",phone.replaceAll("[^0-9]",""),"type","template","template",Map.of("name",metaTemplate,"language",Map.of("code",metaLanguage))))
       .retrieve().toBodilessEntity();return true;}
      catch(Exception e){return false;}
    }
}
