package dev.serverdev.antibaritone.session;

/** Kinds of player actions captured from the wire or from Bukkit events. */
public enum ActionKind {
    DIG_START,
    DIG_FINISH,
    DIG_ABORT,
    PLACE
}