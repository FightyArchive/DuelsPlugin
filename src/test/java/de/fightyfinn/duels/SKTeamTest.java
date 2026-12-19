package de.fightyfinn.duels;

import net.skstudios.team.TeamStore;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class SKTeamTest {
    @Test void liveRoster() {
        var store=new TeamStore(null,null,null);
        var hook=new SKTeamHook(()->store,()->true);
        UUID a=UUID.randomUUID(), b=UUID.randomUUID();
        assertNull(hook.team(a));
        var team=store.create("Wolves",a,"Alpha");
        store.addMember(team,b,"Beta",Set.of());
        String id=hook.team(a);
        assertNotNull(id);
        assertEquals(id,hook.team(b));
        assertEquals("Wolves",hook.name(id));
        assertEquals(Set.of(a,b),hook.members(id));
        assertTrue(hook.captain(a,id));
        assertFalse(hook.captain(b,id));
        store.setLeader(team,b);
        assertTrue(hook.captain(b,id));
        assertFalse(hook.captain(a,id));
        store.removeMember(team,a,false);
        assertNull(hook.team(a));
        assertEquals(Set.of(b),hook.members(id));
        store.disband(team);
        assertTrue(hook.members(id).isEmpty());
        assertNull(hook.team(b));
    }
}
