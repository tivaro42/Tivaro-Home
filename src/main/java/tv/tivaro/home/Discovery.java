package tv.tivaro.home;

import java.net.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

final class Discovery {
    // Jellyfin's UDP discovery protocol. No credentials are sent during discovery.
    static Map<String,String> find(){
        Set<InetAddress> addresses=new LinkedHashSet<>();
        try{
            addresses.add(InetAddress.getByName("255.255.255.255"));
            for(NetworkInterface nic:Collections.list(NetworkInterface.getNetworkInterfaces())){
                if(!nic.isUp()||nic.isLoopback())continue;
                for(InterfaceAddress addr:nic.getInterfaceAddresses())
                    if(addr.getBroadcast()!=null)addresses.add(addr.getBroadcast());
            }
        }catch(Exception ignored){}
        return probe(addresses);
    }
    static Map<String,String> probe(Set<InetAddress> addresses){
        Map<String,String> servers=new LinkedHashMap<>();
        try(DatagramSocket socket=new DatagramSocket()){
            socket.setBroadcast(true);
            byte[] query="Who is JellyfinServer?".getBytes(StandardCharsets.UTF_8);
            for(InetAddress dst:addresses)try{socket.send(new DatagramPacket(query,query.length,dst,7359));}catch(Exception ignored){}
            long end=System.nanoTime()+2500000000L;
            socket.setSoTimeout(300);
            while(System.nanoTime()<end&&servers.size()<16){
                try{
                    DatagramPacket packet=new DatagramPacket(new byte[4096],4096);
                    socket.receive(packet);
                    JSONObject obj=new JSONObject(new String(packet.getData(),0,packet.getLength(),StandardCharsets.UTF_8));
                    URI uri=new URI(obj.getString("Address"));
                    if(!Arrays.asList("http","https").contains(uri.getScheme())||uri.getUserInfo()!=null||uri.getQuery()!=null||uri.getFragment()!=null)continue;
                    if(!packet.getAddress().getHostAddress().equals(uri.getHost()))continue;
                    servers.put(uri.toString(),obj.optString("Name","Jellyfin")+"  ·  "+uri);
                }catch(Exception ignored){}
            }
        }catch(Exception ignored){}
        return servers;
    }
}
