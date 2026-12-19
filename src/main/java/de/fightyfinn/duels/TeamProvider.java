package de.fightyfinn.duels;

import java.util.Set;
import java.util.UUID;

/** An external roster. The namespace keeps provider ratings separate. */
interface TeamProvider {
    String namespace();
    String team(UUID player);
    boolean captain(UUID player, String id);
    String name(String id);
    Set<UUID> members(String id);
    String menuCommand();
    String chatCommand();
}
