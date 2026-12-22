package com.dev.HiddenBATHAuto.service.productmaster;

import java.util.concurrent.ConcurrentHashMap;

/** Ephemeral counters only. No product contents, results or registration permissions. */
public final class ValidationProgress {
  private ValidationProgress() {}
  public record Status(String stage,long inspected,int part,int total) {}
  private record Key(String session,String ticket) {}
  private static final ConcurrentHashMap<Key,Status> active=new ConcurrentHashMap<>();
  private static final ThreadLocal<Key> local=new ThreadLocal<>();
  public static void start(String session,String ticket) {
    if(session==null || ticket==null || !ticket.matches("[a-zA-Z0-9-]{16,64}"))return;
    Key key=new Key(session,ticket);
    if(active.putIfAbsent(key,new Status("입력 구조 확인",0,0,0))==null)local.set(key);
  }
  public static void finish(){
    Key key=local.get();
    if(key!=null)active.remove(key);
    local.remove();
  }
  public static Status read(String session,String ticket){return active.get(new Key(session,ticket));}
  static void update(String stage,long inspected,int part,int total){
    Key key=local.get();
    if(key!=null)active.replace(key,new Status(stage,inspected,part,total));
  }
}
