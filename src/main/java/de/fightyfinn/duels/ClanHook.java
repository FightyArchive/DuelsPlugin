package de.fightyfinn.duels;

import de.hannezhd.clanSystem.ClanSystem;
import de.hannezhd.clanSystem.model.Clan;
import java.util.*;
import org.bukkit.plugin.Plugin;

final class ClanHook implements TeamProvider {
    public String namespace(){return "clan";}
    public String menuCommand(){return "clansystem:clan";}
    public String chatCommand(){return "clansystem:clanchat";}
    private final de.hannezhd.clanSystem.manager.ClanManager manager;
    private final java.util.function.BooleanSupplier enabled;
    ClanHook(Plugin source){
        this(((ClanSystem)source).clanManager(),source::isEnabled);
    }
    ClanHook(de.hannezhd.clanSystem.manager.ClanManager manager, java.util.function.BooleanSupplier enabled){
        this.enabled=enabled;
        this.manager=Objects.requireNonNull(manager);
    }
    public String team(UUID player){
        if(!enabled.getAsBoolean())return null;
        return manager.byPlayer(player).map(c->c.uniqueId().toString()).orElse(null);
    }
    private Optional<Clan> find(String id){
        if(id==null||!enabled.getAsBoolean())return Optional.empty();
        return manager.byId(UUID.fromString(id));
    }
    public boolean captain(UUID player,String id){return find(id).filter(c->c.isOwner(player)).isPresent();}
    public String name(String id){return find(id).map(Clan::name).orElse("Former clan").replace("<","");}
    public Set<UUID> members(String id){return find(id).map(c->Set.copyOf(c.memberIds())).orElse(Set.of());}
}
