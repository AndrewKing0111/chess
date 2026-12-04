package service;

import chess.ChessGame;
import dataaccess.*;
import model.*;


public class Service {

    private final AuthDAO auths;
    private final GameDAO games;
    private final UserDAO users;


    public Service(DAOFactory factory) throws DataAccessException {
        this.auths = factory.createAuthDAO();
        this.games = factory.createGameDAO();
        this.users = factory.createUserDAO();
    }

    public void clear() throws DataAccessException {
        auths.clear();
        games.clear();
        users.clear();
    }

    public AuthData registerUser(UserData registerRequest) throws DataAccessException {
        users.registerUser(registerRequest);
        return auths.createAuth(registerRequest.username());
    }

    public AuthData loginUser(LoginData loginRequest) throws DataAccessException {
        users.loginUser(loginRequest);
        return auths.createAuth(loginRequest.username());
    }

    public void logoutUser(String authToken) throws DataAccessException {
        auths.logoutUser(authToken);
    }

    public int createGame(RequestCreateGame gameRequest) throws DataAccessException {
        auths.checkAuth(gameRequest.authToken());
        return games.createGame(gameRequest);
    }

    public GameListData listGames(String authToken) throws DataAccessException {
        auths.checkAuth(authToken);
        return games.listGames(authToken);
    }

    public void joinGame(RequestJoinGame joinRequest) throws DataAccessException {
        auths.checkAuth(joinRequest.authToken());
        games.joinGame(joinRequest, auths.getUsername(joinRequest.authToken()));
    }

    public GameData getGame(String authToken, int desiredGameID) throws DataAccessException {
        auths.checkAuth(authToken);
        var gameList = games.listGames(authToken);
        for (var game : gameList.games()) {
            if (game.gameID() == desiredGameID) {
                return game;
            }
        }
        return null;
    }

    public String getUsername(String authToken) throws DataAccessException {
        return auths.getUsername(authToken);
    }

    public void updateGame(String authToken, GameData game) throws DataAccessException {
        auths.checkAuth(authToken);
        games.updateGame(game, game.gameID());
    }

    public void leaveGame(String authToken, GameData game, ChessGame.TeamColor teamColor) throws DataAccessException {
        auths.checkAuth(authToken);
        games.leaveGame(authToken, game, game.gameID(), teamColor);
    }
}
