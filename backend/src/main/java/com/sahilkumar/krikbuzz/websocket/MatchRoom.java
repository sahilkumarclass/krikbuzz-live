package com.sahilkumar.krikbuzz.websocket;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;

/** This instance's fans of one match, plus how far its ball stream has been broadcast. */
@RequiredArgsConstructor
class MatchRoom {

    final String matchId;
    final Set<ClientConnection> connections = ConcurrentHashMap.newKeySet();
    /** Guarded by this. Starts at the persisted sequence when the room is created. */
    long lastBroadcastSeq;

    MatchRoom(String matchId, long lastBroadcastSeq) {
        this(matchId);
        this.lastBroadcastSeq = lastBroadcastSeq;
    }
}
