package de.fightyfinn.duels;
import de.hannezhd.clanSystem.model.*;
import de.hannezhd.clanSystem.manager.ClanManager;
import java.util.*;
public class ClanTest {
 @org.junit.jupiter.api.Test void verify(){
  UUID a=UUID.randomUUID(),b=UUID.randomUUID(),id=UUID.randomUUID();
  Clan c=new Clan(id,"Wolves","WLV",ClanColor.FALLBACK,a,"Alpha",1,0,0L,0,false,0L);
  c.addMemberInternal(new ClanMember(a,"Alpha",ClanRank.values()[0],0,0,0L));
  c.addMemberInternal(new ClanMember(b,"Beta",ClanRank.values()[1],0,0,0L));
  ClanManager manager=new ClanManager(null,null);
  manager.loadAll(List.of(c));
  ClanHook h=new ClanHook(manager,()->true);
  String group=h.team(a);
  assert group.equals(id.toString())&&group.equals(h.team(b));
  assert h.team(UUID.randomUUID())==null;
  assert h.captain(a,group)&&!h.captain(b,group);
  assert h.members(group).equals(Set.of(a,b));
  c.name("Stars");c.owner(b);
  assert h.name(group).equals("Stars")&&h.captain(b,group)&&!h.captain(a,group);
  manager.loadAll(List.of());
  assert h.team(a)==null&&h.members(group).isEmpty();
  System.out.println("ClanSystem integration passed");
 }
}



