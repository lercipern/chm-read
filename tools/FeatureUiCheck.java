/*
 * CHM Reader
 * Author: Yolo Zhang
 * Copyright (c) 2026 Yolo Zhang
 * SPDX-License-Identifier: GPL-3.0-only OR LicenseRef-CHM-Reader-Commercial
 * License: https://www.gnu.org/licenses/gpl-3.0.html
 *
 * This software is dual-licensed under GPL-3.0-only or a commercial license.
 * Commercial use without GPL obligations requires a commercial license.
 * Contact: zylzyl2006@163.com
 *
 * See LICENSE and COMMERCIAL-LICENSE.md in the project root for details.
 */

import com.zyl.chmreader.ChmReaderApp;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeView;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.web.WebView;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;

/**
 * Developer UI test for search, highlighting and bookmarks.
 *
 * Usage: FeatureUiCheck <file.chm> <search query> [screenshot.png]
 */
@SuppressWarnings({"unchecked", "rawtypes"})
public final class FeatureUiCheck {

    private static String query;
    private static String screenshot;
    private static String searchScreenshot;
    private static long deadline;
    private static Stage stage;

    public static void main(String[] args) {
        query = args.length > 1 ? args[1] : "CHM";
        screenshot = args.length > 2 ? args[2] : null;
        searchScreenshot = args.length > 3 ? args[3] : null;
        Thread driver = new Thread(() -> {
            try {
                Thread.sleep(5000);
            } catch (InterruptedException ignored) {
            }
            Platform.runLater(FeatureUiCheck::startChecks);
        }, "feature-ui-check-driver");
        driver.setDaemon(true);
        driver.start();
        Application.launch(ChmReaderApp.class, args);
    }

    private static void startChecks() {
        stage = primaryStage();
        if (stage == null) {
            System.out.println("STAGE=null");
            Platform.exit();
            return;
        }
        Scene scene = stage.getScene();
        WebView web = (WebView) scene.lookup("#webView");
        TextField searchField = (TextField) scene.lookup("#searchField");
        Button searchButton = (Button) scene.lookup("#searchButton");
        ListView<?> results = (ListView<?>) scene.lookup("#searchResults");
        Label mode = (Label) scene.lookup("#searchModeLabel");
        TreeView<?> indexTree = (TreeView<?>) scene.lookup("#indexTree");
        ListView<?> bookmarks = (ListView<?>) scene.lookup("#bookmarkList");

        System.out.println("HOME_LOCATION=" + web.getEngine().getLocation());
        System.out.println("HOME_TITLE=" + web.getEngine().getTitle());
        System.out.println("INDEX_TOP_ITEMS=" + (indexTree == null || indexTree.getRoot() == null
                ? -1 : indexTree.getRoot().getChildren().size()));

        searchField.setText(query);
        searchButton.fire();
        deadline = System.currentTimeMillis() + 30000;
        waitForSearch(web, results, mode, bookmarks, scene);
    }

    private static void waitForSearch(WebView web, ListView<?> results, Label mode,
            ListView<?> bookmarks, Scene scene) {
        PauseTransition pause = new PauseTransition(Duration.millis(300));
        pause.setOnFinished(event -> {
            if (!results.getItems().isEmpty()) {
                System.out.println("SEARCH_MODE=" + mode.getText());
                System.out.println("SEARCH_COUNT=" + results.getItems().size());
                System.out.println("SEARCH_FIRST=" + results.getItems().get(0));
                results.getSelectionModel().select(0);
                PauseTransition beforeOpen = new PauseTransition(Duration.millis(800));
                beforeOpen.setOnFinished(openEvent -> {
                    save(primaryStage(), searchScreenshot);
                    MouseEvent click = new MouseEvent(MouseEvent.MOUSE_CLICKED,
                            0, 0, 0, 0, MouseButton.PRIMARY, 2,
                            false, false, false, false, true, false, false, true,
                            false, false, null);
                    results.fireEvent(click);
                    PauseTransition wait = new PauseTransition(Duration.millis(2500));
                    wait.setOnFinished(done -> finish(web, bookmarks, scene));
                    wait.play();
                });
                beforeOpen.play();
            } else if (System.currentTimeMillis() > deadline) {
                System.out.println("SEARCH_MODE=" + mode.getText());
                System.out.println("SEARCH_COUNT=0 (timeout)");
                Platform.exit();
            } else {
                waitForSearch(web, results, mode, bookmarks, scene);
            }
        });
        pause.play();
    }

    private static void finish(WebView web, ListView<?> bookmarks, Scene scene) {
        System.out.println("RESULT_LOCATION=" + web.getEngine().getLocation());
        System.out.println("RESULT_TITLE=" + web.getEngine().getTitle());
        try {
            Object marks = web.getEngine().executeScript(
                    "document.querySelectorAll('mark').length");
            System.out.println("HIGHLIGHT_MARKS=" + marks);
        } catch (Exception e) {
            System.out.println("HIGHLIGHT_ERROR=" + e);
        }

        Button addBookmark = (Button) scene.lookup("#addBookmarkButton");
        addBookmark.fire();
        System.out.println("BOOKMARK_COUNT=" + bookmarks.getItems().size());
        PauseTransition pause = new PauseTransition(Duration.millis(1200));
        pause.setOnFinished(event -> {
            save(stage, screenshot);
            Platform.exit();
        });
        pause.play();
    }

    private static Stage primaryStage() {
        for (Window window : new ArrayList<>(Window.getWindows())) {
            if (window instanceof Stage && window.isShowing()) {
                return (Stage) window;
            }
        }
        return null;
    }

    private static void save(Stage stage, String path) {
        try {
            if (path == null || stage == null) {
                return;
            }
            WritableImage image = stage.getScene().snapshot(null);
            BufferedImage buffered = new BufferedImage(
                    (int) image.getWidth(), (int) image.getHeight(),
                    BufferedImage.TYPE_INT_ARGB);
            PixelReader reader = image.getPixelReader();
            for (int y = 0; y < buffered.getHeight(); y++) {
                for (int x = 0; x < buffered.getWidth(); x++) {
                    buffered.setRGB(x, y, reader.getArgb(x, y));
                }
            }
            ImageIO.write(buffered, "png", new File(path));
            System.out.println("SCREENSHOT=" + path + " "
                    + buffered.getWidth() + "x" + buffered.getHeight());
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
