package client.websocket;

import chess.ChessGame;
import chess.ChessMove;
import com.google.gson.Gson;
import client.ResponseException;
import com.google.gson.JsonObject;
import jakarta.websocket.*;
import websocket.commands.LeaveCommand;
import websocket.commands.MakeMoveCommand;
import websocket.commands.ResignCommand;
import websocket.commands.UserGameCommand;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;

//need to extend Endpoint for websocket to work properly
public class WebSocketFacade extends Endpoint {

    Session session;
    NotificationObserver notificationObserver;

    public WebSocketFacade(String url, NotificationObserver notificationObserver) throws ResponseException {
        try {
            url = url.replace("http", "ws");
            URI socketURI = new URI(url + "/ws");
            this.notificationObserver = notificationObserver;

            WebSocketContainer container = ContainerProvider.getWebSocketContainer();
            this.session = container.connectToServer(this, socketURI);

            Gson gson = new Gson();

            session.addMessageHandler(String.class, message -> {
                var json = gson.fromJson(message, JsonObject.class);
                var header = gson.fromJson(json, ServerMessage.class);

                switch (header.getServerMessageType()) {
                    case NOTIFICATION -> notificationObserver.notify(
                            gson.fromJson(json, NotificationMessage.class));

                    case LOAD_GAME -> {
                        var loaded = gson.fromJson(json, LoadGameMessage.class);
                        notificationObserver.loadGame(loaded.getGame());
                    }

                    case ERROR -> notificationObserver.showError(
                            json.get("errorMessage").getAsString());
                }
            });
        } catch (DeploymentException | IOException | URISyntaxException ex) {
            throw new ResponseException(ResponseException.Code.ServerError, ex.getMessage());
        }
    }

    //Endpoint requires this method, but you don't have to do anything
    @Override
    public void onOpen(Session session, EndpointConfig endpointConfig) {
    }

    public void connect(String authToken, int gameID) throws ResponseException {
        try {
            var command = new UserGameCommand(UserGameCommand.CommandType.CONNECT, authToken, gameID);
            this.session.getBasicRemote().sendText(new Gson().toJson(command));
        } catch (Exception ex) {
            throw new ResponseException(ResponseException.Code.ServerError, ex.getMessage());
        }
    }

    public void makeMove(String authToken, int gameID, ChessMove move) throws ResponseException {
        try {
            var command = new MakeMoveCommand(UserGameCommand.CommandType.MAKE_MOVE, authToken, gameID, move);
            this.session.getBasicRemote().sendText(new Gson().toJson(command));
        } catch (IOException ex) {
            throw new ResponseException(ResponseException.Code.ServerError, ex.getMessage());
        }
    }

    public void resign(String authToken, int gameID, boolean observing) throws ResponseException {
        try {
            var command = new ResignCommand(UserGameCommand.CommandType.RESIGN, authToken, gameID, observing);
            this.session.getBasicRemote().sendText(new Gson().toJson(command));
        } catch (IOException ex) {
            throw new ResponseException(ResponseException.Code.ServerError, ex.getMessage());
        }
    }

    public void leave(String authToken, int gameID, ChessGame.TeamColor teamColor, boolean observing) throws ResponseException {
        try {
            var command = new LeaveCommand(UserGameCommand.CommandType.LEAVE, authToken, gameID, teamColor, observing);
            this.session.getBasicRemote().sendText(new Gson().toJson(command));
        } catch (IOException ex) {
            throw new ResponseException(ResponseException.Code.ServerError, ex.getMessage());
        }
    }

}
