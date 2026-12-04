package server.websocket;

import chess.ChessGame;
import chess.ChessPosition;
import chess.InvalidMoveException;
import com.google.gson.Gson;
import dataaccess.DataAccessException;
import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsCloseHandler;
import io.javalin.websocket.WsConnectContext;
import io.javalin.websocket.WsConnectHandler;
import io.javalin.websocket.WsMessageContext;
import io.javalin.websocket.WsMessageHandler;
import model.GameData;
import service.Service;
import websocket.commands.LeaveCommand;
import websocket.commands.MakeMoveCommand;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

import static chess.ChessGame.TeamColor.*;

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
    public void handleMessage(WsMessageContext ctx) throws DataAccessException {
        var connection = new SessionConnection(ctx.session);
        try {
            var command = new Gson().fromJson(ctx.message(), UserGameCommand.class);
            switch (command.getCommandType()) {
                case CONNECT:
                    connect(connection, command);
                    var loadGame = new LoadGameMessage(ServerMessage.ServerMessageType.LOAD_GAME,
                            service.getGame(command.getAuthToken(), command.getGameID()));
                    connections.sendTo(connection, loadGame);
                    break;
                case MAKE_MOVE:
                    var moveCommand = new Gson().fromJson(ctx.message(), MakeMoveCommand.class);
                    makeMove(connection, moveCommand);
                    break;
                case LEAVE:
                    var leaveCommand = new Gson().fromJson(ctx.message(), LeaveCommand.class);
                    leave(connection, leaveCommand);
                case RESIGN:
                    resign(connection, command);
            }
        } catch (Exception ex) {
            throw new DataAccessException("the server experienced an internal error");
        }
    }

    private void connect(SessionConnection connection, UserGameCommand command) throws DataAccessException {
        Integer gameID = command.getGameID();
        if (gameID == null) {
            throw new DataAccessException("Missing game ID");
        }

        String authToken = command.getAuthToken();
        GameData gameData = null;
        try {
            gameData = service.getGame(authToken, gameID);
            if (gameData == null) {
                var gameNotFoundError = new ErrorMessage("Game not found.");
                connections.sendTo(connection, gameNotFoundError);
                return;
            }
        } catch (DataAccessException ex) {
            var gameNotFoundError = new ErrorMessage("Bad authorization.");
            connections.sendTo(connection, gameNotFoundError);
            return;
        }

        String username = service.getUsername(authToken);
        String role = "an observer";
        if (username.equals(gameData.whiteUsername())) {
            role = "WHITE";
        } else if (username.equals(gameData.blackUsername())) {
            role = "BLACK";
        }

        connections.add(connection, gameID, username);

        var notification = new NotificationMessage(
                ServerMessage.ServerMessageType.NOTIFICATION,
                username + " joined the game as " + role + ".");
        connections.broadcastToGame(gameID, connection, notification);
    }

    private void makeMove(SessionConnection connection, MakeMoveCommand command) throws DataAccessException {
        Integer gameID = command.getGameID();

        String authToken = command.getAuthToken();
        GameData gameData = null;
        try {
            gameData = service.getGame(authToken, gameID);
            if (gameData == null) {
                var gameNotFoundError = new ErrorMessage("Game not found.");
                connections.sendTo(connection, gameNotFoundError);
                return;
            }
        } catch (DataAccessException ex) {
            var gameNotFoundError = new ErrorMessage("Bad authorization.");
            connections.sendTo(connection, gameNotFoundError);
            return;
        }

        String username = service.getUsername(authToken);
        try {
            ChessGame.TeamColor currentTurn = gameData.game().getTeamTurn();
            if ((currentTurn == WHITE && gameData.whiteUsername().equals(username)) ||
                    (currentTurn == BLACK && gameData.blackUsername().equals(username))){
                ChessPosition start = command.getMove().getStartPosition();
                char startLetter = getLetter(start.getColumn());
                ChessPosition end = command.getMove().getEndPosition();
                char endLetter = getLetter(end.getColumn());

                var startPiece = gameData.game().getBoard().getPiece(start);
                if (startPiece == null) {
                    connections.sendTo(connection, new ErrorMessage(
                            "Error: No piece on " + startLetter + start.getRow() + "."));
                    return;
                }
                if (startPiece.getTeamColor() != currentTurn) {
                    var error = new ErrorMessage("You tried to move an opponent's piece.");
                    connections.sendTo(connection, error);
                    return;
                }
                var pieceType = startPiece.getPieceType();
                var capturedPiece = gameData.game().getBoard().getPiece(end);
                try {
                    gameData.game().makeMove(command.getMove());
                    var moveNotification = new NotificationMessage(
                            ServerMessage.ServerMessageType.NOTIFICATION,
                            username + " moved " +
                                    pieceType + " from " + startLetter + start.getRow() + " to " +
                                    endLetter + end.getRow() + ",");
                    connections.broadcastToGame(gameID, connection, moveNotification);


                    if (capturedPiece != null) {
                        String opponentUsername = currentTurn == WHITE
                                ? gameData.blackUsername()
                                : gameData.whiteUsername();

                        var pieceTakenNotification = new NotificationMessage(
                                ServerMessage.ServerMessageType.NOTIFICATION,
                                username + "'s " + pieceType + " took "
                                        + opponentUsername + "'s " + capturedPiece.getPieceType());
                        connections.broadcastToGame(gameID, null, pieceTakenNotification);
                    }
                    service.updateGame(authToken, gameData);
                } catch (DataAccessException ex) {
                    var gameNotFoundError = new ErrorMessage("Invalid move.");
                    connections.sendTo(connection, gameNotFoundError);
                }

                var loadGame = new LoadGameMessage(ServerMessage.ServerMessageType.LOAD_GAME, gameData);
                connections.broadcastToGame(gameID, null, loadGame);
            } else {
                var error = new ErrorMessage("Not your turn.");
                connections.sendTo(connection, error);
            }
        } catch (InvalidMoveException ex) {
            var gameNotFoundError = new ErrorMessage("Invalid move.");
            connections.sendTo(connection, gameNotFoundError);
        }
    }

    private char getLetter(int n) {
        return (char)(n - 1 + 'a');
    }

    private void leave(Connection connection, LeaveCommand command)
            throws DataAccessException{
        String username = service.getUsername(command.getAuthToken());
        var authToken = command.getAuthToken();
        var gameData = service.getGame(authToken, command.getGameID());
        if (!command.isObserving()) {
            if (username.equals(gameData.whiteUsername())) {
                service.leaveGame(authToken, gameData, WHITE);
            } else if (username.equals(gameData.blackUsername())) {
                service.leaveGame(authToken, gameData, BLACK);
            }
        }
        removeAndNotify(connection, " left the game.");
    }

    private void resign(Connection connection, UserGameCommand command) {

    }

    @Override
    public void handleClose(WsCloseContext ctx) {
        removeAndNotify(new SessionConnection(ctx.session), " disconnected.");
    }

    private void removeAndNotify(Connection connection, String suffix) {
        var membership = connections.remove(connection);
        if (membership == null) {
            return;
        }

        var notification = new NotificationMessage(
                ServerMessage.ServerMessageType.NOTIFICATION,
                membership.username() + suffix);
        connections.broadcastToGame(membership.gameID(), connection, notification);
    }
}