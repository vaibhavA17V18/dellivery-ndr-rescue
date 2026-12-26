package com.dellivery.ndr.voice;
import org.springframework.web.client.RestClient;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
public final class ExotelClient {
    private final String exotelAccount,exotelKey,exotelToken,exotelHost,exotelCaller,exotelFlow;
    private final RestClient http=RestClient.create();
    public ExotelClient(String account,String key,String token,String host,String caller,String flow){
        exotelAccount=account;exotelKey=key;exotelToken=token;exotelHost=host;exotelCaller=caller;exotelFlow=flow;
    }
    public boolean voice(String phone){
      if(exotelAccount.isBlank()||exotelKey.isBlank()||exotelToken.isBlank()||exotelCaller.isBlank()||exotelFlow.isBlank()||!exotelHost.matches("[a-zA-Z0-9.-]+"))return false;
      try{var form=new LinkedMultiValueMap<String,String>();form.add("From",phone);form.add("CallerId",exotelCaller);form.add("Url",exotelFlow);
      http.post().uri("https://"+exotelHost+"/v1/Accounts/{account}/Calls/connect.json",exotelAccount).headers(h->h.setBasicAuth(exotelKey,exotelToken))
       .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().toBodilessEntity();return true;}
      catch(Exception e){return false;}
    }
}
