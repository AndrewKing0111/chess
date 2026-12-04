package server.websocket;

import com.google.gson.Gson;
import dataaccess.DataAccessException;
import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsCloseHandler;
import io.javalin.websocket.WsConnectContext;
import io.javalin.websocket.WsConnectHandler;
import io.javalin.websocket.WsMessageContext;
import io.javalin.websocket.WsMessageHandler;
import service.Service;
import websocket.commands.MakeMoveCommand;
import websocket.commands.UserGameCommand;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

public class WebSocketHandler implements WsConnectHandler, WsMessageHandler, WsCloseHandler {

    private final ConnectionManager connections;
    private final Service service;

    public WebSocketHandler(ConnectionManager connections, Service service) {
        this.connections = connections;
        this.service = service;
    }

    @Override
    public void handleConnect(WsConnectContext ctx) {
        System.out.println("Websocket connected");
        ctx.enableAutomaticPings();
    }

    @Override
    public void handleMessage(WsMessageContext ctx) {
        var connection = new SessionConnection(ctx.session);
        try {
            var command = new Gson().fromJson(ctx.message(), UserGameCommand.class);
            switch (command.getCommandType()) {
                case CONNECT:
                    connect(connection, command);
                    break;
                case MAKE_MOVE:
                    command = new Gson().fromJson(ctx.message(), MakeMoveCommand.class);
                    makeMove(connection, (MakeMoveCommand) command);
                    break;
                case LEAVE:
                    leave(connection);
                    break;
            }
        } catch (Exception ex) {
            //
        }
    }

    private void connect(SessionConnection connection, UserGameCommand command) throws DataAccessException {
        Integer gameID = command.getGameID();
        if (gameID == null) {
            throw new DataAccessException("Missing game ID");
        }

        String authToken = command.getAuthToken();
        var game = service.getGame(authToken, gameID);
        if (game == null) {
            throw new DataAccessException("Game not found");
        }

        String username = service.getUsername(authToken);
        String role = "an observer";
        if (username.equals(game.whiteUsername())) {
            role = "White";
        } else if (username.equals(game.blackUsername())) {
            role = "Black";
        }

        connections.add(connection, gameID, username);

        var notification = new NotificationMessage(
                ServerMessage.ServerMessageType.NOTIFICATION,
                username + " joined the game as " + role + ".");
        connections.broadcastToGame(gameID, connection, notification);
    }

    private void makeMove(SessionConnection connection, MakeMoveCommand command) {

    }

    @Override
    public void handleClose(WsCloseContext ctx) {
        System.out.println("Websocket closed");
        leave(new SessionConnection(ctx.session));
    }

    private void leave(Connection connection) {
        var membership = connections.remove(connection);
        if (membership == null) {
            return;
        }
        var message = String.format("%s left the game.", membership.username());
        var notification = new NotificationMessage(ServerMessage.ServerMessageType.NOTIFICATION, message);
        connections.broadcastToGame(membership.gameID(), connection, notification);
    }
}