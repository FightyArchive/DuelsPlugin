package de.fightyfinn.duels;
import java.util.*;
public class QueueTest {
 @org.junit.jupiter.api.Test void verify() {
  SoloQueue q=new SoloQueue();
  UUID a=UUID.randomUUID(),b=UUID.randomUUID(),c=UUID.randomUUID();
  assert q.join(a,1000);
  assert !q.join(a,5000);
  assert q.seconds(a,6000)==5;
  assert q.pair((x,y)->true).isEmpty();
  q.join(b,5000);q.join(c,6000);
  assert q.size()==3;
  assert q.pair((x,y)->true).equals(List.of(a,b));
  assert q.pair((x,y)->!x.equals(a)).equals(List.of(b,c));
  assert q.pair((x,y)->false).isEmpty();
  assert q.leave(a)&&!q.leave(a);
  assert q.join(a,8000);
  assert q.snapshot().equals(List.of(b,c,a));
  q.leave(b);q.leave(c);
  assert q.contains(a)&&q.size()==1;
  System.out.println("Queue tests passed");
 }
}

