package de.fightyfinn.duels;

import net.skstudios.team.Team;
import net.skstudios.team.TeamPlugin;
import net.skstudios.team.TeamStore;
import org.bukkit.plugin.Plugin;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

final class SKTeamHook implements TeamProvider {
    private final Supplier<TeamStore> store;
    private final BooleanSupplier enabled;

    SKTeamHook(Plugin plugin) {
        this(((TeamPlugin)plugin)::teams,plugin::isEnabled);
    }

    SKTeamHook(Supplier<TeamStore> store, BooleanSupplier enabled) {
        this.store=store;
        this.enabled=enabled;
    }

    public String namespace(){return "skteam";}
    public String menuCommand(){return "skteam:team";}
    public String chatCommand(){return "skteam:team chat";}

    // A recreated team with the same name must not inherit the previous team's rating.
    private String key(Team team) {
        return team.created()+"-"+Base64.getUrlEncoder().withoutPadding()
            .encodeToString(team.id().getBytes(StandardCharsets.UTF_8));
    }

    public String team(UUID player) {
        if(!enabled.getAsBoolean())return null;
        Team team=store.get().of(player);
        return team==null?null:key(team);
    }

    private Team find(String id) {
        if(id==null||!enabled.getAsBoolean())return null;
        int split=id.indexOf('-');
        if(split<1)return null;
        try {
            String name=new String(Base64.getUrlDecoder().decode(id.substring(split+1)),StandardCharsets.UTF_8);
            Team team=store.get().byName(name);
            return team!=null&&key(team).equals(id)?team:null;
        }catch(IllegalArgumentException ex){return null;}
    }

    public boolean captain(UUID player,String id) {
        Team team=find(id);
        return team!=null&&team.isLeader(player);
    }
    public String name(String id) {
        Team team=find(id);
        return team==null?"Former team":team.name().replace("<","");
    }
    public Set<UUID> members(String id) {
        Team team=find(id);
        return team==null?Set.of():Set.copyOf(team.members());
    }
}
