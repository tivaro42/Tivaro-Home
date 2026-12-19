package tv.tivaro.home;
import java.net.*;
import java.util.*;
class Probe {
 public static void main(String[] args)throws Exception{
  try(DatagramSocket server=new DatagramSocket(7359,InetAddress.getLoopbackAddress())){
   Thread mock=new Thread(()->{
    try{
     server.setSoTimeout(3500);
     DatagramPacket req=new DatagramPacket(new byte[512],512);
     server.receive(req);
     if(!"Who is JellyfinServer?".equals(new String(req.getData(),0,req.getLength())))throw new AssertionError();
     for(String address:new String[]{"https://example.com","http://127.0.0.1:8096","http://127.0.0.1:8096"}){
      byte[] data=("{\"Address\":\""+address+"\",\"Name\":\"Local\"}").getBytes();
      server.send(new DatagramPacket(data,data.length,req.getSocketAddress()));
     }
    }catch(Exception e){throw new RuntimeException(e);}
   });
   mock.start();
   Map<String,String> result=Discovery.probe(Collections.singleton(InetAddress.getLoopbackAddress()));
   if(result.size()!=1||!result.containsKey("http://127.0.0.1:8096")) throw new AssertionError(result);
   System.out.println("Discovery passed");
  }
 }
}
