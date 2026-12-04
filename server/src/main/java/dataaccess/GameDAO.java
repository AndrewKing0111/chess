package dataaccess;

import chess.ChessGame;
import model.*;

public interface GameDAO {
    int createGame(RequestCreateGame gameRequest) throws DataAccessException;

    GameListData listGames(String authToken) throws DataAccessException;

    void joinGame(RequestJoinGame joinRequest, String username) throws DataAccessException;

    void updateGame(GameData game, int gameID) throws DataAccessException;

    void leaveGame(String authToken, GameData game, int gameID, ChessGame.TeamColor teamColor) throws DataAccessException;

    void clear() throws DataAccessException;
}
