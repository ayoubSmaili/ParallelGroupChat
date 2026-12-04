package com.chat.client;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.TextInputDialog;
import javafx.stage.Stage;

/**
 * Main entry point for the JavaFX Desktop Chat Client.
 * Prompts for a username, loads the Scene Builder FXML layout and CSS stylesheet,
 * and hands control over to ChatController.
 */
public class  ChatClientApp extends Application {

    @Override
    public void start(Stage stage) throws Exception {
        // 1. Ask the user for their display name before opening the main chat window
        TextInputDialog dialog = new TextInputDialog("Student");
        dialog.setTitle("Login");
        dialog.setHeaderText("Enter your username:");
        String username = dialog.showAndWait().orElse("User" + (int) (Math.random() * 100));

        // 2. Load the visual layout designed in Scene Builder (chat_view.fxml)
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/chat/client/chat_view.fxml"));
        Parent root = loader.load();

        // 3. Create the Scene and attach the external CSS stylesheet (style.css)
        Scene scene = new Scene(root, 1020, 660);
        scene.getStylesheets().add(getClass().getResource("/com/chat/client/style.css").toExternalForm());

        // 4. Retrieve the FXML controller and start the TCP chat session
        ChatController controller = loader.getController();
        controller.initSession(stage, username, "127.0.0.1", 5000);

        // 5. Configure and display the primary application window
        stage.setMinWidth(760);
        stage.setMinHeight(520);
        stage.setTitle("Parallel Chat — " + username);
        stage.setScene(scene);
        stage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}