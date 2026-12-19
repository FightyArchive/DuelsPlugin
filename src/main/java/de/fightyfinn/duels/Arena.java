package de.fightyfinn.duels;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.enchantments.Enchantment;

import de.fightyfinn.duels.gui.*;
import de.fightyfinn.duels.util.ChatPrompt;
import de.fightyfinn.duels.util.WarmupTeleport;
import net.kyori.adventure.text.Component;
import java.io.*;
import java.util.*;

public final class Arena extends org.bukkit.plugin.java.JavaPlugin implements Listener {
    record Invite(String team, long expires) {}
    record Challenge(UUID host, boolean teams, long expires,String from,String to) {}
    private final Map<UUID,Invite> invites=new HashMap<>();
    private final Map<UUID,Challenge> challenges=new HashMap<>();
    private final Map<UUID,Integer> sides=new HashMap<>();
    private final Set<UUID> eliminated=new HashSet<>();
    private final String[] ratingKeys=new String[2];
    private long deadline;
    private TeamProvider provider;
    private record Ready(String group,long until){}
    private final Map<UUID,Ready> readyUntil=new HashMap<>();
    private boolean ready(UUID id){
        Ready state=readyUntil.get(id);
        return state!=null&&state.until()>System.currentTimeMillis()&&state.group().equals(team(id));
    }
    private String groupName(String id){return provider==null?id:provider.name(id);}
    private String groupMode(){return provider==null?"team":provider.namespace();}
    private Set<UUID> lineup(Player leader){
        String group=team(leader.getUniqueId());
        if(provider==null)return roster(group);
        Set<UUID> result=new LinkedHashSet<>();
        result.add(leader.getUniqueId());
        for(UUID id:roster(group)){
            if(ready(id)&&eligible(Bukkit.getPlayer(id))&&!queue.contains(id))result.add(id);
        }
        return result;
    }
    private void providerMenu(Player p,String group){
        var gui=new SchiggyGui(Component.text("Team duels"),3);
        List<String> info=new ArrayList<>();
        if(group!=null){
            info.add("<gold>"+rating("elo."+groupMode()+"."+group)+" Elo");
            for(UUID member:roster(group)){
                Player online=Bukkit.getPlayer(member);
                if(online==null||!p.canSee(online))continue;
                if(info.size()>=15){info.add("<gray>More members in the team menu");break;}
                info.add((provider.captain(member,group)?"<gold>Owner  ":ready(member)?"<green>Ready  ":"<gray>Online  ")+online.getName());
            }
        }
        info.add("<yellow>Open "+(groupMode().equals("skteam")?"SKTeam":"ClanSystem"));
        button(gui,13,ItemBuilder.of(Material.WHITE_BANNER).name("<aqua>"+(group==null?"Join a team":groupName(group))).lore(info).build(),p,()->{
            p.closeInventory();p.performCommand(provider.menuCommand());
        });
        if(group!=null){
            if(captain(p,group))button(gui,15,ItemBuilder.of(Material.SHIELD).name("<gold>Challenge a team").build(),p,()->opponents(p,true,0));
            else button(gui,15,ItemBuilder.of(Material.LIME_DYE).name("<green>Ready up").build(),p,()->{duels(p,"ready","");lobby(p);});
        }
        button(gui,11,ItemBuilder.of(Material.ARROW).name("<gray>Back").build(),p,()->lobby(p));
        gui.open(p);
    }

    private boolean moving;
    public boolean inMatch(UUID id){return sides.containsKey(id) && !eliminated.contains(id);}
    private YamlConfiguration data;
    private File file;
    private final Map<UUID, Location[]> selection=new HashMap<>();
    private Bounds bounds, activeBounds;
    private record Bounds(UUID world,int minX,int minY,int minZ,int maxX,int maxY,int maxZ) {
        boolean contains(Location at){
            return world.equals(at.getWorld().getUID()) && at.getBlockX()>=minX && at.getBlockX()<=maxX
                && at.getBlockY()>=minY && at.getBlockY()<=maxY && at.getBlockZ()>=minZ && at.getBlockZ()<=maxZ;
        }
    }
    private void readBounds(){
        var section=getConfig().getConfigurationSection("arena");
        if(section==null){bounds=null;return;}
        bounds=new Bounds(UUID.fromString(section.getString("world","")),section.getInt("minX"),section.getInt("minY"),section.getInt("minZ"),
            section.getInt("maxX"),section.getInt("maxY"),section.getInt("maxZ"));
    }
    private NamespacedKey wandKey(){return new NamespacedKey(this,"arena_wand");}
    private void area(Player p,String action){
        require(p.hasPermission("duel.setup"),"No permission.");
        switch(action){
            case "wand" -> {
                var wand=ItemBuilder.of(Material.BLAZE_ROD).name("<aqua>Arena selector")
                    .lore("<gray>Left and right click opposite corners","<gray>Then use /area save").build();
                wand.editMeta(m->m.getPersistentDataContainer().set(wandKey(),org.bukkit.persistence.PersistentDataType.BYTE,(byte)1));
                require(p.getInventory().addItem(wand).isEmpty(),"Make a free inventory slot first.");
                p.sendMessage("Select two opposite corners including the full height. Use /area save.");
            }
            case "save" -> {
                require(sides.isEmpty(),"Finish the match first.");
                var pair=selection.get(p.getUniqueId());
                require(pair!=null&&pair[0]!=null&&pair[1]!=null&&pair[0].getWorld()==pair[1].getWorld(),"Select both corners in the same world.");
                Location a=pair[0], b=pair[1];
                require(a.getBlockX()!=b.getBlockX()&&a.getBlockZ()!=b.getBlockZ()&&a.getBlockY()!=b.getBlockY(),"Select a 3D area, including its height.");
                var section=getConfig().createSection("arena");
                section.set("world",a.getWorld().getUID().toString());
                section.set("minX",Math.min(a.getBlockX(),b.getBlockX()));section.set("maxX",Math.max(a.getBlockX(),b.getBlockX()));
                section.set("minY",Math.min(a.getBlockY(),b.getBlockY()));section.set("maxY",Math.max(a.getBlockY(),b.getBlockY()));
                section.set("minZ",Math.min(a.getBlockZ(),b.getBlockZ()));section.set("maxZ",Math.max(a.getBlockZ(),b.getBlockZ()));
                saveConfig();readBounds();selection.remove(p.getUniqueId());
                p.sendMessage("Arena saved. Set /duel setspawn 1 and /duel setspawn 2 inside the area.");
            }
            case "clear" -> {
                require(sides.isEmpty(),"Finish the match first.");
                getConfig().set("arena",null);saveConfig();readBounds();p.sendMessage("Arena bounds removed.");
            }
            default -> p.sendMessage("Use /area wand, /area save or /area clear.");
        }
    }
    @EventHandler public void select(PlayerInteractEvent e){
        if(e.getHand()!=EquipmentSlot.HAND || e.getClickedBlock()==null || e.getItem()==null ||
            e.getItem().getType()!=Material.BLAZE_ROD || !e.getItem().getItemMeta().getPersistentDataContainer().has(wandKey(),org.bukkit.persistence.PersistentDataType.BYTE))return;
        e.setCancelled(true);Player p=e.getPlayer();
        if(!p.hasPermission("duel.setup")||sides.containsKey(p.getUniqueId()))return;
        int n=e.getAction().isLeftClick()?0:1;
        var loc=e.getClickedBlock().getLocation();
        selection.computeIfAbsent(p.getUniqueId(),k->new Location[2])[n]=loc;
        p.sendMessage("Corner "+(n+1)+" | "+loc.getBlockX()+", "+loc.getBlockY()+", "+loc.getBlockZ());
    }
    @EventHandler(ignoreCancelled=true) public void boundary(PlayerMoveEvent e){
        if(activeBounds==null || !e.hasChangedBlock())return;
        UUID id=e.getPlayer().getUniqueId();
        if(sides.containsKey(id)&&!eliminated.contains(id)&&!activeBounds.contains(e.getTo())){
            e.setCancelled(true);e.getPlayer().sendActionBar(Component.text("Stay inside the arena"));
        }
    }
    private void later(Player p,Runnable action){
        Bukkit.getScheduler().runTask(this,()->{if(p.isOnline()&&!sides.containsKey(p.getUniqueId()))action.run();});
    }
    private void dispatch(Player p,String command){
        later(p,()->{p.closeInventory();p.performCommand("duels:"+command);});
    }
    private void prompt(Player p,String command,String question){
        later(p,()->{
            p.closeInventory();p.sendMessage(question+" Type cancel to stop.");
            ChatPrompt.ask(this,p,input->{
                if(input!=null && !input.isBlank() && !sides.containsKey(p.getUniqueId()))
                    p.performCommand("duels:"+command+" "+input.strip());
            });
        });
    }
    private void menu(Player p,String group){
        if(provider!=null){providerMenu(p,group);return;}
        UUID id=p.getUniqueId();
        var gui=new SchiggyGui(Component.text(group==null?"Teams":"Team | "+group),group==null?3:6);
        if(group==null){
            gui.set(11,ItemBuilder.of(Material.WRITABLE_BOOK).name("<aqua>Create a team").lore("<gray>Choose a name in chat").build(),
                e->prompt(p,"team create","Enter a team name (2-16 characters)."));
            Invite invite=invites.get(id);
            if(invite!=null && invite.expires()>System.currentTimeMillis())
                gui.set(15,ItemBuilder.of(Material.LIME_DYE).name("<green>Join "+invite.team()).build(),e->dispatch(p,"team join "+invite.team()));
            else gui.set(15,ItemBuilder.of(Material.PAPER).name("<gray>No invitations").build());
        }else{
            boolean leader=captain(p,group);
            var members=roster(group);
            gui.set(4,ItemBuilder.of(Material.NETHER_STAR).name("<aqua>"+group).lore("<gold>"+rating("elo."+groupMode()+"."+group)+" Elo",
                "<gray>"+members.size()+" members","<gray>Click for duel rankings").build(),e->dispatch(p,"duel top"));
            int slot=9;
            for(UUID member:members){
                if(slot>=27)break;
                var account=Bukkit.getOfflinePlayer(member);
                String name=Objects.toString(account.getName(),"Member");
                boolean lead=member.toString().equals(data.getString("teams."+group+".captain"));
                boolean manage=leader&&!member.equals(id);
                gui.set(slot++,ItemBuilder.head(account).name((lead?"<gold>":"<aqua>")+name)
                    .lore(lead?"<gold>Captain":"<gray>Member",account.isOnline()?"<green>Online":"<gray>Offline",
                        manage?"<gray>Click to manage":"<gray>Team roster").build(),
                    e->{if(manage)later(p,()->memberMenu(p,group,member,name));});
            }
            gui.set(29,ItemBuilder.of(Material.COMPASS).name("<aqua>Team home").lore("<gray>Travel to your meeting point").build(),e->dispatch(p,"team home"));
            gui.set(31,ItemBuilder.of(Material.FEATHER).name("<aqua>Team chat").lore("<gray>/tc <message>").build(),e->prompt(p,"teamchat","Enter your team message."));
            gui.set(33,ItemBuilder.of(Material.SHIELD).name("<green>Ready for a duel").build(),e->dispatch(p,"duel ready"));
            if(leader){
                gui.set(38,ItemBuilder.of(Material.OAK_SIGN).name("<green>Invite player").build(),e->prompt(p,"team invite","Enter a player name."));
                gui.set(40,ItemBuilder.of(Material.LODESTONE).name("<yellow>Set team home here").build(),e->dispatch(p,"team sethome"));
            }
            gui.set(51,ItemBuilder.of(Material.BARRIER).name("<red>Leave team").lore("<gray>Shift-click to confirm").build(),e->{if(e.isShiftClick())dispatch(p,"team leave");});
        }
        gui.open(p);
    }
    private void memberMenu(Player p,String group,UUID member,String name){
        if(!captain(p,group)||!group.equals(team(member)))return;
        var gui=new SchiggyGui(Component.text("Manage | "+name),3);
        gui.set(11,ItemBuilder.of(Material.GOLDEN_HELMET).name("<gold>Transfer captain role").lore("<gray>Shift-click to confirm").build(),
            e->{if(e.isShiftClick())dispatch(p,"team promote "+member);});
        gui.set(13,ItemBuilder.of(Material.ARROW).name("<gray>Back").build(),e->dispatch(p,"team"));
        gui.set(15,ItemBuilder.of(Material.RED_DYE).name("<red>Remove from team").lore("<gray>Shift-click to confirm").build(),
            e->{if(e.isShiftClick())dispatch(p,"team kick "+member);});
        gui.open(p);
    }
    private void chat(Player p,String message){
        if(provider!=null){
            if(groupMode().equals("skteam"))p.sendMessage("Use /skteam:team chat to toggle team chat.");
            else p.performCommand(provider.chatCommand()+" "+message);
            return;
        }
        String group=team(p.getUniqueId());
        require(group!=null,"Join a team first.");
        require(!message.isBlank(),"Use /tc <message>.");
        Component line=Component.text("[Team] "+p.getName()+" | ",net.kyori.adventure.text.format.NamedTextColor.AQUA)
            .append(Component.text(message,net.kyori.adventure.text.format.NamedTextColor.WHITE));
        for(UUID member:roster(group)){Player target=Bukkit.getPlayer(member);if(target!=null)target.sendMessage(line);}
    }


    public void onEnable(){
        var sk=Bukkit.getPluginManager().getPlugin("SKTeam");
        var plugin=Bukkit.getPluginManager().getPlugin("ClanSystem");
        if(sk!=null&&sk.isEnabled()&&getConfig().getBoolean("use-skteam",true)){
            provider=new SKTeamHook(sk);
            getLogger().info("Using SKTeam for team duels.");
        }else if(plugin!=null&&plugin.isEnabled()&&getConfig().getBoolean("use-clansystem",true)){
            provider=new ClanHook(plugin);
            getLogger().info("Using HanneZHD ClanSystem for team duels.");
        }else getLogger().info("Using built-in teams.");
        Bukkit.getPluginManager().registerEvents(new GuiListener(),this);
        Bukkit.getPluginManager().registerEvents(new de.fightyfinn.duels.util.ChatPrompt.ChatListener(),this);
        saveDefaultConfig();readBounds();
        file=new File(getDataFolder(),"players.yml");
        data=YamlConfiguration.loadConfiguration(file);
        Bukkit.getPluginManager().registerEvents(this,this);
        Bukkit.getScheduler().runTaskTimer(this,()->{
            long now=System.currentTimeMillis();
            challenges.values().removeIf(i->i.expires()<now);
            invites.values().removeIf(i->i.expires()<now);
            if(!sides.isEmpty() && now>=deadline) finish(-1);
            tickQueue();
        },20,20);
    }
    private void save(){try{data.save(file);}catch(IOException e){getLogger().severe(e.toString());}}
    private String team(UUID id){return provider!=null?provider.team(id):data.getString("members."+id);}
    private boolean captain(Player p,String name){return provider!=null?provider.captain(p.getUniqueId(),name):name!=null && p.getUniqueId().toString().equals(data.getString("teams."+name+".captain"));}
    private Set<UUID> roster(String team){
        if(provider!=null)return provider.members(team);
        Set<UUID> ids=new LinkedHashSet<>();
        var section=data.getConfigurationSection("members");
        if(section!=null) for(String key:section.getKeys(false)) if(team.equals(section.getString(key))) ids.add(UUID.fromString(key));
        return ids;
    }
    private long expiry(){return System.currentTimeMillis()+1000L*Math.clamp(getConfig().getInt("invite-seconds"),5,600);}
    public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        if(!(sender instanceof Player p)){sender.sendMessage("Players only.");return true;}
        String action=args.length==0?"help":args[0].toLowerCase(Locale.ROOT);
        String arg=args.length>1?args[1]:"";
        try{
            if(command.getName().equals("team")&&groupMode().equals("skteam")){
                p.performCommand(provider.menuCommand()+(args.length==0?"":" "+String.join(" ",args)));
                return true;
            }
            if(command.getName().equals("area"))area(p,action);
            else if(command.getName().equals("teamchat"))chat(p,String.join(" ",args));
            else if(command.getName().equals("team")&&action.equals("chat"))chat(p,String.join(" ",Arrays.copyOfRange(args,1,args.length)));
            else if(command.getName().equals("team")) teams(p,action,arg);
            else duels(p,action,arg);
        }catch(IllegalArgumentException ex){p.sendMessage(ex.getMessage());}
        return true;
    }
    private void require(boolean ok,String message){if(!ok) throw new IllegalArgumentException(message);}
    private void teams(Player p,String action,String arg){
        if(provider!=null){menu(p,team(p.getUniqueId()));return;}
        UUID id=p.getUniqueId();String group=team(id);
        require(!sides.containsKey(id),"Finish your match first.");
        switch(action){
            case "help","menu","list" -> menu(p,group);
            case "sethome" -> {
                require(captain(p,group),"Only the captain can set a team home.");
                data.set("teams."+group+".home",p.getLocation());save();p.sendMessage("Team home saved.");
            }
            case "home" -> {
                Location home=data.getLocation("teams."+group+".home");
                require(group!=null&&home!=null&&home.isWorldLoaded(),"Ask your captain to set a team home first.");
                WarmupTeleport.start(this,p,home,Math.clamp(getConfig().getInt("home-delay",3),1,30),true,false,
                    left->p.sendActionBar(Component.text("Team home in "+left+"s")),
                    result->p.sendMessage(result==WarmupTeleport.Result.SUCCESS?"Welcome home!":"Teleport cancelled: "+result.name().toLowerCase(Locale.ROOT)));
            }
            case "kick","promote" -> {
                require(captain(p,group),"Only the captain can manage members.");
                UUID member=roster(group).stream().filter(u->u.toString().equals(arg)||arg.equalsIgnoreCase(Bukkit.getOfflinePlayer(u).getName())).findFirst().orElse(null);
                require(member!=null&&!member.equals(id)&&!sides.containsKey(member),"Choose another available team member.");
                if(action.equals("kick")){
                    data.set("members."+member,null);readyUntil.remove(member);
                }else data.set("teams."+group+".captain",member.toString());
                save();p.sendMessage("Team updated.");
                Player other=Bukkit.getPlayer(member);
                if(other!=null)other.sendMessage(action.equals("kick")?"You were removed from "+group:"You now lead "+group);
            }
            case "create" -> {
                String name=arg.toLowerCase(Locale.ROOT);
                require(group==null && name.matches("[a-z0-9_]{2,16}") && !data.contains("teams."+name),"Choose an unused team name (2-16 characters) while teamless.");
                data.set("teams."+name+".captain",id.toString());data.set("members."+id,name);save();p.sendMessage("Created team "+name);
            }
            case "invite" -> {
                Player other=Bukkit.getPlayerExact(arg);
                require(captain(p,group)&&other!=null&&team(other.getUniqueId())==null,"Invite an online teamless player as captain.");
                invites.put(other.getUniqueId(),new Invite(group,expiry()));other.sendMessage("Join "+group+" with /team join");p.sendMessage("Invitation sent.");
            }
            case "join" -> {
                Invite invitation=invites.remove(id);
                require(group==null&&invitation!=null&&invitation.expires()>System.currentTimeMillis(),"No valid invitation.");
                String name=invitation.team();require(arg.isEmpty()||arg.equals(name),"Invitation changed. Reopen /team.");
                require(data.contains("teams."+name)&&roster(name).size()<Math.clamp(getConfig().getInt("max-team-size"),2,16),"Team unavailable or full.");
                data.set("members."+id,name);save();p.sendMessage("Joined "+name);
            }
            case "leave" -> {
                require(group!=null,"You have no team.");
                require(!captain(p,group)||roster(group).size()==1,"Other members must leave before the captain.");
                if(captain(p,group)){data.set("teams."+group,null); invites.values().removeIf(i->i.team().equals(group));}
                readyUntil.remove(id);data.set("members."+id,null);save();p.sendMessage("Left "+group);
            }
            default -> p.sendMessage("Team: "+Objects.toString(group,"none")+" | /team create <name>, invite <player>, join, leave");
        }
    }
    private void button(SchiggyGui gui, int slot, ItemStack icon, Player p, Runnable run) {
        gui.set(slot,icon,event -> later(p,()->{
            if(p.getOpenInventory().getTopInventory().getHolder()!=gui)return;
            try {run.run();} catch(IllegalArgumentException ex){p.sendMessage(ex.getMessage());}
        }));
    }
    private final SoloQueue queue=new SoloQueue();
    private boolean configured(){
        for(String key:List.of("spawn1","spawn2")){
            Location at=getConfig().getLocation(key);
            if(at==null||!at.isWorldLoaded()||(bounds!=null&&!bounds.contains(at)))return false;
        }
        return true;
    }
    private boolean eligible(Player p){
        return p!=null && p.isOnline() && !p.isDead() && p.getGameMode()==GameMode.SURVIVAL
            && !sides.containsKey(p.getUniqueId());
    }
    private void joinQueue(Player p){
        UUID id=p.getUniqueId();
        require(configured(),"Staff must set both arena spawns first.");
        require(eligible(p),"Join the queue in Survival while outside a match.");
        require(queue.join(id,System.currentTimeMillis()),"Already queued. Use /duel leave to cancel.");
        readyUntil.remove(id);
        challenges.values().removeIf(c->c.host().equals(id));
        p.closeInventory();
        p.sendMessage("Joined ranked 1v1. Use /duel leave to cancel.");
        tickQueue();
    }
    private void tickQueue(){
        if(queue.size()==0)return;
        long now=System.currentTimeMillis();
        boolean setup=configured();
        int place=0;
        for(UUID id:queue.snapshot()){
            Player p=Bukkit.getPlayer(id);
            if(!setup||!eligible(p)){
                queue.leave(id);
                if(p!=null)p.sendMessage("Solo queue cancelled. Check arena and Survival mode.");
                continue;
            }
            long seconds=queue.seconds(id,now);
            String time=String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60);
            p.sendActionBar(Component.text("1v1  •  "+(sides.isEmpty()?"Searching":"Arena busy")+"  •  #"+(++place)+"  •  "+time+"  •  /duel leave",
                net.kyori.adventure.text.format.NamedTextColor.AQUA));
        }
        if(!sides.isEmpty()||queue.size()<2)return;
        var pair=queue.pair((a,b)->{
            Player x=Bukkit.getPlayer(a),y=Bukkit.getPlayer(b);
            return x!=null&&y!=null&&x.canSee(y)&&y.canSee(x);
        });
        if(pair.isEmpty())return;
        Player a=Bukkit.getPlayer(pair.get(0)),b=Bukkit.getPlayer(pair.get(1));
        try{start(a,b,false);}
        catch(IllegalArgumentException ex){
            for(UUID id:pair){
                queue.leave(id);
                Player p=Bukkit.getPlayer(id);
                if(p!=null)p.sendMessage(ex.getMessage());
            }
        }
    }

    private void lobby(Player p){
        UUID id=p.getUniqueId();
        String group=team(id);
        var gui=new SchiggyGui(Component.text("Duels  •  Ranked arena"),5);
        String status=getConfig().getLocation("spawn1")==null||getConfig().getLocation("spawn2")==null?
            "<yellow>Waiting for setup":sides.isEmpty()?"<green>Available":"<red>Match in progress";
        gui.set(4,ItemBuilder.head(p).name("<aqua><bold>"+p.getName()).lore(
            "<gray>Solo Elo  <white>"+rating("elo.solo."+id),
            group==null?"<gray>No team":"<gray>"+groupName(group)+" Elo  <white>"+rating("elo."+groupMode()+"."+group),
            "<gray>Arena  "+status).build());
        boolean queued=queue.contains(id);
        button(gui,11,ItemBuilder.of(queued?Material.RED_DYE:Material.DIAMOND_SWORD)
            .name(queued?"<red><bold>Leave solo queue":"<aqua><bold>1v1 Solo")
            .lore("<gray>Ranked  •  Own gear","<gray>In queue  <white>"+queue.size(),
                queued?"<yellow>Click to cancel":"<yellow>Click to find a match").build(),p,()->{
                    if(!queued){joinQueue(p);return;}
                    duels(p,"leave","");lobby(p);
                });
        button(gui,20,ItemBuilder.of(Material.CROSSBOW).name("<aqua>Direct challenge")
            .lore("<gray>Choose a specific opponent").build(),p,()->opponents(p,false,0));
        button(gui,15,ItemBuilder.of(Material.SHIELD).name("<gold><bold>Team duel")
            .lore("<gray>Equal teams of 2 or more","<gray>Captains challenge each other","","<yellow>Browse teams").build(),p,()->opponents(p,true,0));
        var request=challenges.get(id);
        Player host=request==null?null:Bukkit.getPlayer(request.host());
        if(host!=null && request.expires()>System.currentTimeMillis()&&p.canSee(host)){
            button(gui,13,ItemBuilder.of(Material.WRITABLE_BOOK).name("<green><bold>Incoming challenge").glow(true)
                .lore("<white>"+host.getName()+"  <gray>•  "+(request.teams()?"Team":"Solo"),
                    "<yellow>Review challenge").build(),p,()->review(p,request));
        }else button(gui,13,ItemBuilder.of(Material.BOOK).name("<gray>No challenges").lore("<yellow>Click to refresh").build(),p,()->lobby(p));
        button(gui,29,ItemBuilder.of(Material.GOLDEN_HELMET).name("<gold>Leaderboard").lore("<gray>Top 10 solo and team Elo").build(),p,()->rankings(p,false));
        button(gui,31,ItemBuilder.of(Material.WHITE_BANNER).name(groupMode().equals("clan")?"<aqua>My clan":"<aqua>My team").lore(provider==null?"<gray>Members, invites and team home":"<gray>Members and ready status").build(),p,()->menu(p,team(id)));
        boolean ready=ready(id);
        button(gui,33,ItemBuilder.of(ready?Material.LIME_DYE:Material.GRAY_DYE).name(ready?"<green>Ready":"<yellow>Ready up")
            .lore("<gray>For team members","<yellow>"+(ready?"Click to cancel":"Click to join your captain")).build(),p,()->{
                if(ready) readyUntil.remove(id); else duels(p,"ready","");
                lobby(p);
            });
        button(gui,40,ItemBuilder.of(Material.BARRIER).name("<red>Close").build(),p,p::closeInventory);
        gui.open(p);
    }
    private void opponents(Player p,boolean teams,int page){
        if(teams&&provider!=null&&!captain(p,team(p.getUniqueId()))){p.sendMessage("Only team leaders can challenge other teams. Members use /duel ready.");providerMenu(p,team(p.getUniqueId()));return;}
        var players=Bukkit.getOnlinePlayers().stream().filter(t->t!=p&&p.canSee(t)&&t.canSee(p)&&!t.isDead()
            &&t.getGameMode()==GameMode.SURVIVAL&&!sides.containsKey(t.getUniqueId())
            &&(!teams||captain(t,team(t.getUniqueId()))&&!Objects.equals(team(p.getUniqueId()),team(t.getUniqueId()))))
            .sorted(Comparator.comparing(Player::getName,String.CASE_INSENSITIVE_ORDER)).toList();
        int last=Math.max(0,(players.size()-1)/21), current=Math.clamp(page,0,last);
        var gui=new SchiggyGui(Component.text((teams?"Team captains":"Solo opponents")+"  •  "+(current+1)+"/"+(last+1)),5);
        if(players.isEmpty())gui.set(22,ItemBuilder.of(Material.COMPASS).name("<yellow>No opponents available").lore("<gray>Check again in a moment").build());
        for(int i=0;i<21 && current*21+i<players.size();i++){
            Player t=players.get(current*21+i);
            String group=team(t.getUniqueId());
            int elo=rating(teams?"elo."+groupMode()+"."+group:"elo.solo."+t.getUniqueId());
            button(gui,10+i/7*9+i%7,ItemBuilder.head(t).name("<aqua>"+t.getName()).lore(
                teams?"<white>"+groupName(group)+"  •  "+lineup(t).size()+" in lineup":"<gray>Solo",
                "<gold>"+elo+" Elo","","<yellow>Send challenge").build(),p,()->{
                    require(t.isOnline()&&p.canSee(t)&&t.canSee(p),"Opponent unavailable.");
                    duels(p,teams?"team":"solo",t.getName());p.closeInventory();
                });
        }
        if(current>0)button(gui,36,ItemBuilder.of(Material.RED_CANDLE).name("<red>Previous").build(),p,()->opponents(p,teams,current-1));
        if(current<last)button(gui,44,ItemBuilder.of(Material.LIME_CANDLE).name("<green>Next").build(),p,()->opponents(p,teams,current+1));
        button(gui,40,ItemBuilder.of(Material.ARROW).name("<gray>Back").build(),p,()->lobby(p));
        button(gui,42,ItemBuilder.of(Material.CLOCK).name("<aqua>Refresh").build(),p,()->opponents(p,teams,current));
        gui.open(p);
    }
    private void review(Player p,Challenge request){
        Player host=Bukkit.getPlayer(request.host());
        require(host!=null&&challenges.get(p.getUniqueId())==request&&request.expires()>System.currentTimeMillis(),"Challenge expired. Reopen /duel.");
        var gui=new SchiggyGui(Component.text("Review challenge"),3);
        gui.set(13,ItemBuilder.head(host).name("<aqua>"+host.getName()).lore(request.teams()?"<gold>Ranked team duel":"<gold>Ranked solo duel","<gray>Use your own gear","<gray>Accept to teleport immediately").build());
        for(boolean accept:List.of(false,true)){
            button(gui,accept?15:11,ItemBuilder.of(accept?Material.LIME_CONCRETE:Material.RED_CONCRETE).name(accept?"<green>Accept":"<red>Decline").build(),p,()->{
                if(challenges.get(p.getUniqueId())!=request){lobby(p);return;}
                duels(p,accept?"accept":"decline","");
                if(!accept)lobby(p);
            });
        }
        button(gui,22,ItemBuilder.of(Material.ARROW).name("<gray>Back").build(),p,()->lobby(p));
        gui.open(p);
    }
    private void rankings(Player p,boolean teams){
        String mode=teams?groupMode():"solo";
        var gui=new SchiggyGui(Component.text("Top 10  •  "+(teams?"Teams":"Solo")),4);
        var scores=data.getConfigurationSection("elo."+mode);
        if(scores==null||scores.getKeys(false).isEmpty())gui.set(13,ItemBuilder.of(Material.PAPER).name("<gray>No ranked results yet").build());
        else{
            int i=0;
            for(String key:scores.getKeys(false).stream().sorted(Comparator.comparingInt((String k)->scores.getInt(k)).reversed().thenComparing(k->k)).limit(10).toList()){
                gui.set(11+i/5*9+i%5,ItemBuilder.of(i==0?Material.GOLD_BLOCK:i==1?Material.IRON_BLOCK:i==2?Material.COPPER_BLOCK:Material.PAPER)
                    .name("<gold>#"+(i+1)+"  <white>"+(teams?groupName(key):data.getString("names."+key,key))).lore("<aqua>"+scores.getInt(key)+" Elo").build());
                i++;
            }
        }
        button(gui,30,ItemBuilder.of(Material.ARROW).name("<gray>Back").build(),p,()->lobby(p));
        button(gui,32,ItemBuilder.of(teams?Material.DIAMOND_SWORD:Material.SHIELD).name(teams?"<aqua>Solo rankings":"<gold>Team rankings").build(),p,()->rankings(p,!teams));
        gui.open(p);
    }
    private void duels(Player p,String action,String arg){
        if(action.equals("help")||action.equals("menu")){lobby(p);return;}
        if(action.equals("decline")){
            Challenge c=challenges.remove(p.getUniqueId());
            if(c!=null&&Bukkit.getPlayer(c.host())!=null)Bukkit.getPlayer(c.host()).sendMessage(p.getName()+" declined the challenge.");
            return;
        }
        UUID id=p.getUniqueId();
        if(action.equals("queue")||(action.equals("solo")&&arg.isEmpty())){joinQueue(p);return;}
        if(action.equals("leave")&&queue.leave(id)){
            p.sendActionBar(Component.empty());p.sendMessage("Left the solo queue.");return;
        }
        if(action.equals("ready")){
            require(!queue.contains(id),"Leave the solo queue first.");
            require(team(id)!=null && !sides.containsKey(id),"Join a team first.");
            readyUntil.put(id,new Ready(team(id),expiry()));
            p.sendMessage("Ready for your captain to enter a team duel.");return;
        }
        if(action.equals("setspawn")){
            require(p.hasPermission("duel.setup")&&List.of("1","2").contains(arg),"Staff: /duel setspawn <1|2>");
            require(sides.isEmpty()&&(bounds==null||bounds.contains(p.getLocation())),"Set this spawn inside the empty arena.");
            getConfig().set("spawn"+arg,p.getLocation());saveConfig();p.sendMessage("Arena spawn saved.");return;
        }
        if(action.equals("top")){rankings(p,arg.equalsIgnoreCase("team"));return;}
        if(action.equals("stats")){lobby(p);return;}
        if(action.equals("leave")&&sides.containsKey(id)){eliminate(id);return;}
        require(!queue.contains(id),"Use /duel leave to exit the solo queue first.");
          require(sides.isEmpty(),"The arena is occupied.");
        if(action.equals("solo")||action.equals("team")){
            Player target=Bukkit.getPlayerExact(arg);
            require(target!=null&&!target.equals(p)&&p.canSee(target)&&target.canSee(p),"Choose an online opponent.");
            boolean teams=action.equals("team");
            if(teams)require(!Objects.equals(team(id),team(target.getUniqueId()))&&captain(p,team(id))&&captain(target,team(target.getUniqueId())),"Challenge the other team's captain.");
            challenges.put(target.getUniqueId(),new Challenge(id,teams,expiry(),team(id),team(target.getUniqueId())));target.sendMessage(p.getName()+" challenges you to a "+action+" duel. Open /duel to respond.");p.sendMessage("Challenge sent.");return;
        }
        if(action.equals("accept")){
            Challenge challenge=challenges.get(id);
            require(challenge!=null&&challenge.expires()>System.currentTimeMillis(),"Challenge expired.");
            Player host=Bukkit.getPlayer(challenge.host());require(host!=null,"Challenger offline.");
            if(challenge.teams())require(Objects.equals(challenge.from(),team(host.getUniqueId()))&&Objects.equals(challenge.to(),team(id)),"Teams changed. Send a new challenge.");
              start(host,p,challenge.teams());challenges.remove(id);return;
        }
        p.sendMessage("/duel solo <player>, team <captain>, accept, leave, stats, top");
    }
    private int rating(String key){return data.getInt(key,getConfig().getInt("starting-elo",1000));}
    private void start(Player a,Player b,boolean teams){
        List<Player> leaders=List.of(a,b);
        if(teams)require(captain(a,team(a.getUniqueId()))&&captain(b,team(b.getUniqueId()))&&!Objects.equals(team(a.getUniqueId()),team(b.getUniqueId())),"Teams changed.");
        List<Set<UUID>> groups=leaders.stream().map(p->teams?lineup(p):Set.of(p.getUniqueId())).toList();
        require(groups.get(0).size()==groups.get(1).size()&&(!teams||groups.get(0).size()>=2),"Both sides need the same number of players, at least two. Members use /duel ready.");
        for(int i=0;i<2;i++){
            require(getConfig().getLocation("spawn"+(i+1))!=null,"Staff must set both arena spawns first.");
            require(bounds==null||bounds.contains(getConfig().getLocation("spawn"+(i+1))),"Staff must set both spawns inside the selected arena.");
            for(UUID id:groups.get(i)){
                Player member=Bukkit.getPlayer(id);
                require(member!=null,"All participants must be online.");
                require(!teams || leaders.contains(member) || ready(id),"Every teammate must use /duel ready.");
                require(member.getGameMode()==GameMode.SURVIVAL&&!member.isDead(),"All participants must be online in Survival.");
            }
        }
        for(int i=0;i<2;i++){
            Player leader=leaders.get(i);ratingKeys[i]="elo."+(teams?groupMode()+"."+team(leader.getUniqueId()):"solo."+leader.getUniqueId());
            data.set("names."+leader.getUniqueId(),leader.getName());
            for(UUID id:groups.get(i)){
                if(queue.leave(id))Bukkit.getPlayer(id).sendActionBar(Component.empty());
                  sides.put(id,i);data.set("return."+id,Bukkit.getPlayer(id).getLocation());
            }
        }
        activeBounds=bounds;save();deadline=System.currentTimeMillis()+60000L*Math.clamp(getConfig().getInt("match-minutes"),1,60);
        for(UUID id:List.copyOf(sides.keySet())){
            readyUntil.remove(id);
            Bukkit.getPlayer(id).closeInventory();
            if(!move(Bukkit.getPlayer(id),getConfig().getLocation("spawn"+(1+sides.get(id))))){finish(-1);return;}
            Bukkit.getPlayer(id).sendMessage("Ranked duel started!");
        }
    }
    private void eliminate(UUID id){
        Integer side=sides.get(id);
        if(side==null||!eliminated.add(id))return;
        if(sides.entrySet().stream().noneMatch(e->e.getValue().equals(side)&&!eliminated.contains(e.getKey())))finish(1-side);
        else restore(id);
    }
    private boolean move(Player p, Location location){
        moving=true;
        try{return p.teleport(location);}finally{moving=false;}
    }
    @EventHandler(ignoreCancelled=true) public void teleport(PlayerTeleportEvent e){
        if(!moving && sides.containsKey(e.getPlayer().getUniqueId()) && !eliminated.contains(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }
    private void restore(UUID id){
        Player p=Bukkit.getPlayer(id);Location loc=data.getLocation("return."+id);
        if(p!=null&&!p.isDead()&&loc!=null&&move(p,loc))data.set("return."+id,null);
    }
    private void finish(int winner){
        if(winner>=0){
            int loser=1-winner,w=rating(ratingKeys[winner]),l=rating(ratingKeys[loser]);
            int delta=Math.max(1,(int)Math.round(Math.clamp(getConfig().getInt("elo-k"),1,100)/(1+Math.pow(10,(w-l)/400.0))));
            data.set(ratingKeys[winner],w+delta);data.set(ratingKeys[loser],l-delta);
        }
        for(UUID id:List.copyOf(sides.keySet())){
            Player p=Bukkit.getPlayer(id);
            if(p!=null)p.sendMessage(winner<0?"Match drawn.":sides.get(id)==winner?"Victory!":"Defeat.");
            restore(id);
        }
        activeBounds=null;sides.clear();eliminated.clear();save();
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void damage(EntityDamageEvent e){
        Entity attacker=e.getDamageSource().getCausingEntity();
        UUID source=attacker==null?null:attacker.getUniqueId(),target=e.getEntity().getUniqueId();
        if(source!=null&&sides.containsKey(source)&&!eliminated.contains(source)&&(!sides.containsKey(target)||eliminated.contains(target)||Objects.equals(sides.get(source),sides.get(target)))){e.setCancelled(true);return;}
        if(!sides.containsKey(target)||!(e.getEntity() instanceof Player p))return;
        if(eliminated.contains(target))return;
        if(source!=null&&!sides.containsKey(source)){e.setCancelled(true);return;}
        if(e.getFinalDamage()>=p.getHealth()){e.setCancelled(true);eliminate(target);}
    }
    @EventHandler public void death(PlayerDeathEvent e){queue.leave(e.getEntity().getUniqueId());}
    @EventHandler public void quit(PlayerQuitEvent e){UUID id=e.getPlayer().getUniqueId();queue.leave(id);challenges.remove(id);challenges.values().removeIf(c->c.host().equals(id));readyUntil.remove(id);selection.remove(id);eliminate(e.getPlayer().getUniqueId());}
    @EventHandler public void join(PlayerJoinEvent e){restore(e.getPlayer().getUniqueId());save();}
    @EventHandler(ignoreCancelled=true) public void commands(PlayerCommandPreprocessEvent e){
        if(inMatch(e.getPlayer().getUniqueId())&&!e.getMessage().equalsIgnoreCase("/duel leave")&&!e.getMessage().equalsIgnoreCase("/duels:duel leave")){e.setCancelled(true);e.getPlayer().sendMessage("Use /duel leave to forfeit.");}
    }
    public void onDisable(){if(!sides.isEmpty())finish(-1);}
}
