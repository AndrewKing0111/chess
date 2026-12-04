package server.websocket;

import websocket.messages.ServerMessage;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks which visitor is on each connection and broadcasts notifications to them.
 * Broadcasting is best effort: a failed connection is dropped and never stops the others.
 */
public class ConnectionManager {
    public record Membership(int gameID, String username) {}

    private final Map<Connection, Membership> members = new ConcurrentHashMap<>();

    public void add(Connection connection, int gameID, String username) {
        members.put(connection, new Membership(gameID, username));
    }

    public Membership remove(Connection connection) {
        return members.remove(connection);
    }

    public void broadcastToGame(int gameID, Connection exclude, ServerMessage message) {
        String json = message.toJson();

        for (var entry : members.entrySet()) {
            Connection recipient = entry.getKey();
            Membership membership = entry.getValue();

            if (membership.gameID() != gameID || recipient.equals(exclude)) {
                continue;
            }

            try {
                if (recipient.isOpen()) {
                    recipient.send(json);
                } else {
                    members.remove(recipient, membership);
                }
            } catch (IOException ex) {
                members.remove(recipient, membership);
            }
        }
    }

    public void sendTo(Connection recipient, ServerMessage message) {
        var membership = members.get(recipient);

        try {
            if (recipient.isOpen()) {
                recipient.send(message.toJson());
                return;
            }
        } catch (IOException ex) {
            // Clean up a failed connection the same way as a closed one.
        }

        if (membership != null) {
            members.remove(recipient, membership);
        }
    }

    public Membership getMembership(Connection connection) {
        return members.get(connection);
    }
}