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

package com.zyl.chmreader;

import javafx.application.Application;
import javafx.application.HostServices;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.concurrent.Task;
import javafx.concurrent.Worker;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.Separator;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToolBar;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.jchmlib.ChmTopicsTree;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * A small CHM reader: table of contents on the left, JavaFX WebView on the
 * right. The actual CHM parsing is done by jchmlib through {@link ChmSession}.
 */
public final class ChmReaderApp extends Application {

    private Stage stage;
    private HostServices hostServices;

    private ChmSession session;
    private WebView webView;
    private WebEngine webEngine;

    private TreeView<ChmTopicsTree> tocTree;
    private ListView<String> filesList;
    private TextField fileFilter;
    private FilteredList<String> fileItems;
    private ObservableList<String> allFiles;
    private TabPane leftTabs;
    private Tab tocTab;
    private Tab indexTab;
    private Tab searchTab;
    private Tab bookmarkTab;
    private Tab filesTab;

    private TreeView<ChmIndexEntry> indexTree;
    private Label indexEmptyLabel;
    private TextField searchField;
    private Button searchButton;
    private Label searchModeLabel;
    private ListView<ChmSearchService.Hit> searchResults;
    private ListView<Bookmark> bookmarkList;
    private Button addBookmarkButton;
    private Button removeBookmarkButton;
    private MenuItem addBookmarkMenuItem;
    private MenuItem removeBookmarkMenuItem;

    private Label statusLabel;
    private Label pageLabel;
    private Label zoomLabel;
    private ProgressIndicator busy;

    private Button openButton;
    private Button backButton;
    private Button forwardButton;
    private Button homeButton;
    private Button refreshButton;

    private MenuItem openMenuItem;
    private MenuItem closeMenuItem;
    private MenuItem backMenuItem;
    private MenuItem forwardMenuItem;
    private MenuItem homeMenuItem;
    private MenuItem refreshMenuItem;
    private MenuItem zoomInMenuItem;
    private MenuItem zoomOutMenuItem;
    private MenuItem zoomResetMenuItem;

    private final List<String> history = new ArrayList<>();
    private int historyIndex = -1;
    private String lastLocalUrl;
    private boolean opening;

    private final ObservableList<Bookmark> bookmarks = FXCollections.observableArrayList();
    private final BookmarkStore bookmarkStore = new BookmarkStore();
    private ChmSearchService searchService;
    private Task<ChmSearchService.Outcome> searchTask;
    private String lastSearchQuery = "";
    private String pendingHighlightQuery;
    private boolean searching;

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        this.hostServices = getHostServices();

        webView = new WebView();
        webView.setId("webView");
        webView.setZoom(1.0);
        webEngine = webView.getEngine();

        BorderPane root = new BorderPane();
        root.setTop(buildTop());
        root.setCenter(buildCenter());
        root.setBottom(buildStatusBar());

        Scene scene = new Scene(root, 1280, 840);
        java.net.URL css = ChmReaderApp.class.getResource("/reader.css");
        if (css != null) {
            scene.getStylesheets().add(css.toExternalForm());
        }

        stage.setScene(scene);
        stage.setTitle("CHM 阅读器");
        stage.setMinWidth(900);
        stage.setMinHeight(600);
        stage.setOnCloseRequest(event -> closeSessionInternal(false));

        configureWebEngine();
        loadWelcome();
        updateNavigationState();
        stage.show();

        Path startupFile = null;
        List<String> args = getParameters().getRaw();
        if (!args.isEmpty()) {
            Path path = Path.of(args.get(0)).toAbsolutePath();
            if (Files.isRegularFile(path)) {
                startupFile = path;
            }
        }
        if (startupFile == null) {
            startupFile = findDefaultChm();
        }
        if (startupFile != null) {
            final Path fileToOpen = startupFile;
            Platform.runLater(() -> openChm(fileToOpen));
        }
    }

    /**
     * Finds the first .chm in the configured default directory. The launchers
     * pass the package/project "chm" directory via chmreader.books.dir; the
     * fallback is ./chm relative to the working directory.
     */
    private Path findDefaultChm() {
        String override = System.getProperty("chmreader.books.dir");
        Path directory = (override != null && !override.trim().isEmpty())
                ? Path.of(override.trim())
                : Path.of(System.getProperty("user.dir", "."), "chm");
        if (!Files.isDirectory(directory)) {
            return null;
        }
        try (Stream<Path> entries = Files.list(directory)) {
            return entries
                    .filter(Files::isRegularFile)
                    .filter(path -> {
                        String name = path.getFileName().toString();
                        return !name.startsWith(".") && name.toLowerCase(Locale.ROOT).endsWith(".chm");
                    })
                    .sorted(Comparator
                            .comparing((Path path) -> path.getFileName().toString().toLowerCase(Locale.ROOT))
                            .thenComparing(path -> path.getFileName().toString()))
                    .findFirst()
                    .orElse(null);
        } catch (Exception ignored) {
            return null;
        }
    }

    private MenuBar buildMenus() {
        openMenuItem = menuItem("打开 CHM...", "Shortcut+O", this::chooseAndOpen);
        closeMenuItem = menuItem("关闭文档", "Shortcut+W", () -> closeSessionInternal(true));
        MenuItem exitMenuItem = menuItem("退出", "Shortcut+Q", () -> {
            closeSessionInternal(false);
            Platform.exit();
        });
        Menu fileMenu = new Menu("文件(_F)");
        fileMenu.getItems().addAll(openMenuItem, closeMenuItem, new SeparatorMenuItem(), exitMenuItem);

        backMenuItem = menuItem("后退", "Alt+Left", this::goBack);
        forwardMenuItem = menuItem("前进", "Alt+Right", this::goForward);
        homeMenuItem = menuItem("首页", "Shortcut+HOME", this::goHome);
        refreshMenuItem = menuItem("刷新", "F5", this::refresh);
        Menu navigateMenu = new Menu("导航(_N)");
        navigateMenu.getItems().addAll(backMenuItem, forwardMenuItem, new SeparatorMenuItem(),
                homeMenuItem, refreshMenuItem);

        zoomInMenuItem = menuItem("放大", null, () -> zoomBy(0.1));
        zoomInMenuItem.setAccelerator(new KeyCodeCombination(KeyCode.EQUALS,
                KeyCombination.SHORTCUT_DOWN));
        zoomOutMenuItem = menuItem("缩小", null, () -> zoomBy(-0.1));
        zoomOutMenuItem.setAccelerator(new KeyCodeCombination(KeyCode.MINUS,
                KeyCombination.SHORTCUT_DOWN));
        zoomResetMenuItem = menuItem("重置缩放", null, () -> setZoom(1.0));
        zoomResetMenuItem.setAccelerator(new KeyCodeCombination(KeyCode.DIGIT0,
                KeyCombination.SHORTCUT_DOWN));
        Menu viewMenu = new Menu("视图(_V)");
        viewMenu.getItems().addAll(zoomInMenuItem, zoomOutMenuItem, zoomResetMenuItem);

        addBookmarkMenuItem = menuItem("添加当前页", "Shortcut+D", this::addCurrentBookmark);
        removeBookmarkMenuItem = menuItem("删除选中书签", null, this::removeSelectedBookmark);
        Menu bookmarkMenu = new Menu("书签(_B)");
        bookmarkMenu.getItems().addAll(addBookmarkMenuItem, removeBookmarkMenuItem);

        MenuItem aboutMenuItem = menuItem("关于", null, this::showAbout);
        MenuItem licenseMenuItem = menuItem("开源许可与商业授权", null, this::showLicense);
        Menu helpMenu = new Menu("帮助(_H)");
        helpMenu.getItems().addAll(aboutMenuItem, licenseMenuItem);

        return new MenuBar(fileMenu, navigateMenu, viewMenu, bookmarkMenu, helpMenu);
    }

    private VBox buildTop() {
        MenuBar menuBar = buildMenus();

        openButton = toolButton("打开 CHM", "打开一个 .chm 文件 (Ctrl+O)", this::chooseAndOpen);
        backButton = toolButton("← 后退", "返回上一页 (Alt+Left)", this::goBack);
        forwardButton = toolButton("前进 →", "前进到下一页 (Alt+Right)", this::goForward);
        homeButton = toolButton("首页", "打开首页", this::goHome);
        refreshButton = toolButton("刷新", "重新加载当前页面 (F5)", this::refresh);

        ToolBar toolBar = new ToolBar(openButton, new Separator(), backButton, forwardButton,
                homeButton, refreshButton);
        toolBar.getStyleClass().add("reader-toolbar");
        return new VBox(menuBar, toolBar);
    }

    private SplitPane buildCenter() {
        allFiles = FXCollections.observableArrayList();
        fileItems = new FilteredList<>(allFiles, item -> true);

        tocTree = new TreeView<>();
        tocTree.setId("tocTree");
        tocTree.setShowRoot(false);
        tocTree.setCellFactory(view -> new TreeCell<ChmTopicsTree>() {
            @Override
            protected void updateItem(ChmTopicsTree item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setTooltip(null);
                } else {
                    String title = item.title;
                    String path = item.path;
                    if (title == null || title.trim().isEmpty()) {
                        title = path == null ? "(无标题)" : path;
                    }
                    setText(title);
                    setTooltip(path == null || path.trim().isEmpty() ? null : new Tooltip(path));
                }
            }
        });
        tocTree.getSelectionModel().selectedItemProperty().addListener((obs, oldItem, newItem) -> {
            if (newItem == null) {
                return;
            }
            ChmTopicsTree node = newItem.getValue();
            if (node == null) {
                return;
            }
            if (node.path != null && !node.path.trim().isEmpty()) {
                navigateToTarget(node.path.trim());
            } else {
                newItem.setExpanded(!newItem.isExpanded());
            }
        });
        tocTab = new Tab("目录", tocTree);

        indexTree = new TreeView<>();
        indexTree.setId("indexTree");
        indexTree.setShowRoot(false);
        indexTree.setCellFactory(view -> new TreeCell<ChmIndexEntry>() {
            @Override
            protected void updateItem(ChmIndexEntry item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setTooltip(null);
                } else {
                    String title = item.getTitle();
                    setText(title == null || title.trim().isEmpty() ? "(无标题)" : title);
                    String target = item.getTarget();
                    setTooltip(target == null || target.trim().isEmpty()
                            ? null : new Tooltip(target));
                }
            }
        });
        indexTree.getSelectionModel().selectedItemProperty().addListener((obs, oldItem, newItem) -> {
            if (newItem == null) {
                return;
            }
            ChmIndexEntry node = newItem.getValue();
            if (node == null) {
                return;
            }
            if (node.getTarget() != null && !node.getTarget().trim().isEmpty()) {
                navigateToTarget(node.getTarget().trim());
            } else {
                newItem.setExpanded(!newItem.isExpanded());
            }
        });
        indexEmptyLabel = new Label("该文档没有关键字索引");
        indexEmptyLabel.getStyleClass().add("empty-label");
        indexEmptyLabel.setMouseTransparent(true);
        indexEmptyLabel.setVisible(false);
        indexTab = new Tab("索引", new StackPane(indexTree, indexEmptyLabel));

        searchModeLabel = new Label("全文搜索");
        searchModeLabel.setId("searchModeLabel");
        searchModeLabel.getStyleClass().add("hint-label");
        searchModeLabel.setWrapText(true);
        searchField = new TextField();
        searchField.setId("searchField");
        searchField.setPromptText("输入关键词，按回车搜索");
        searchField.getStyleClass().add("search-field");
        searchField.setOnAction(event -> startSearch());
        searchButton = new Button("搜索");
        searchButton.setId("searchButton");
        searchButton.setOnAction(event -> startSearch());
        HBox searchRow = new HBox(6, searchField, searchButton);
        HBox.setHgrow(searchField, Priority.ALWAYS);
        searchResults = new ListView<>();
        searchResults.setId("searchResults");
        searchResults.setPlaceholder(new Label("输入关键词开始全文搜索"));
        searchResults.setCellFactory(list -> new ListCell<ChmSearchService.Hit>() {
            @Override
            protected void updateItem(ChmSearchService.Hit item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                Label title = new Label(item.getTitle());
                title.getStyleClass().add("result-title");
                title.setWrapText(true);
                Label snippet = new Label(item.getSnippet());
                snippet.getStyleClass().add("result-snippet");
                snippet.setWrapText(true);
                Label path = new Label(item.getPath());
                path.getStyleClass().add("result-path");
                VBox box = new VBox(2, title, snippet, path);
                box.setPadding(new Insets(4, 2, 4, 2));
                box.prefWidthProperty().bind(list.widthProperty().subtract(42));
                setText(null);
                setGraphic(box);
            }
        });
        searchResults.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                openSelectedSearchResult();
            }
        });
        searchResults.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                openSelectedSearchResult();
            }
        });
        VBox searchBox = new VBox(8, searchModeLabel, searchRow, searchResults);
        searchBox.setPadding(new Insets(8));
        VBox.setVgrow(searchResults, Priority.ALWAYS);
        searchTab = new Tab("搜索", searchBox);

        bookmarkList = new ListView<>(bookmarks);
        bookmarkList.setId("bookmarkList");
        bookmarkList.setPlaceholder(new Label("尚未添加书签（Ctrl+D 添加当前页）"));
        bookmarkList.setCellFactory(list -> new ListCell<Bookmark>() {
            @Override
            protected void updateItem(Bookmark item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                Label title = new Label(item.getTitle());
                title.getStyleClass().add("result-title");
                title.setWrapText(true);
                Label target = new Label(item.getTarget());
                target.getStyleClass().add("result-path");
                target.setWrapText(true);
                VBox box = new VBox(2, title, target);
                box.setPadding(new Insets(4, 2, 4, 2));
                box.prefWidthProperty().bind(list.widthProperty().subtract(42));
                setText(null);
                setGraphic(box);
            }
        });
        bookmarkList.getSelectionModel().selectedItemProperty().addListener(
                (obs, oldItem, newItem) -> updateBookmarkState());
        bookmarkList.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                openSelectedBookmark();
            }
        });
        bookmarkList.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                openSelectedBookmark();
            } else if (event.getCode() == KeyCode.DELETE) {
                removeSelectedBookmark();
            }
        });
        addBookmarkButton = new Button("添加当前页");
        addBookmarkButton.setId("addBookmarkButton");
        addBookmarkButton.setOnAction(event -> addCurrentBookmark());
        removeBookmarkButton = new Button("删除选中");
        removeBookmarkButton.setId("removeBookmarkButton");
        removeBookmarkButton.setOnAction(event -> removeSelectedBookmark());
        HBox bookmarkButtons = new HBox(6, addBookmarkButton, removeBookmarkButton);
        VBox bookmarkBox = new VBox(8, bookmarkButtons, bookmarkList);
        bookmarkBox.setPadding(new Insets(8));
        VBox.setVgrow(bookmarkList, Priority.ALWAYS);
        bookmarkTab = new Tab("书签", bookmarkBox);

        fileFilter = new TextField();
        fileFilter.setPromptText("按文件名筛选...");
        fileFilter.getStyleClass().add("search-field");
        fileFilter.textProperty().addListener((obs, oldText, newText) -> applyFileFilter());

        filesList = new ListView<>(fileItems);
        filesList.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                openSelectedFile();
            }
        });
        filesList.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                openSelectedFile();
            }
        });

        VBox filesBox = new VBox(8, fileFilter, filesList);
        filesBox.setPadding(new Insets(8));
        VBox.setVgrow(filesList, Priority.ALWAYS);
        filesTab = new Tab("文件", filesBox);

        leftTabs = new TabPane(tocTab, indexTab, searchTab, bookmarkTab, filesTab);
        leftTabs.setId("leftTabs");
        leftTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        leftTabs.setPrefWidth(340);
        leftTabs.setMinWidth(220);
        searchButton.setDisable(true);

        SplitPane split = new SplitPane(leftTabs, webView);
        split.setDividerPositions(0.27);
        return split;
    }

    private HBox buildStatusBar() {
        statusLabel = new Label("就绪");
        statusLabel.getStyleClass().add("status-label");

        pageLabel = new Label();
        pageLabel.getStyleClass().add("page-label");
        pageLabel.setMaxWidth(420);

        zoomLabel = new Label("100%");
        zoomLabel.getStyleClass().add("zoom-label");

        busy = new ProgressIndicator();
        busy.setPrefSize(16, 16);
        busy.setMinSize(16, 16);
        busy.setMaxSize(16, 16);
        busy.setVisible(false);
        busy.managedProperty().bind(busy.visibleProperty());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox bar = new HBox(10, busy, statusLabel, spacer, pageLabel, zoomLabel);
        bar.getStyleClass().add("status-bar");
        return bar;
    }

    private MenuItem menuItem(String text, String accelerator, Runnable action) {
        MenuItem item = new MenuItem(text);
        if (accelerator != null) {
            item.setAccelerator(KeyCombination.keyCombination(accelerator));
        }
        item.setOnAction(event -> action.run());
        return item;
    }

    private Button toolButton(String text, String tooltip, Runnable action) {
        Button button = new Button(text);
        button.setTooltip(new Tooltip(tooltip));
        button.setOnAction(event -> action.run());
        return button;
    }

    private void configureWebEngine() {
        webEngine.getLoadWorker().stateProperty().addListener((obs, oldState, state) -> {
            if (state == Worker.State.RUNNING) {
                setBusy(true);
                statusLabel.setText("正在加载页面...");
            } else if (state == Worker.State.SUCCEEDED) {
                setBusy(false);
                if (session != null) {
                    statusLabel.setText("就绪");
                    rewriteSpecialLinks();
                    highlightPendingQuery();
                }
                updateWindowTitle();
            } else if (state == Worker.State.FAILED) {
                setBusy(false);
                Throwable error = webEngine.getLoadWorker().getException();
                statusLabel.setText("页面加载失败" + (error == null ? "" : "：" + error));
            } else if (state == Worker.State.CANCELLED) {
                setBusy(false);
            }
        });

        webEngine.locationProperty().addListener((obs, oldUrl, newUrl) -> {
            if (newUrl == null || newUrl.isEmpty()) {
                return;
            }
            if (session != null && session.isLocalUrl(newUrl)) {
                lastLocalUrl = newUrl;
                recordHistory(newUrl);
                updatePageLabel(newUrl);
                return;
            }
            if (session == null) {
                return;
            }
            if (isEmbeddedChmUrl(newUrl)) {
                String mapped = mapEmbeddedChmUrl(newUrl);
                if (mapped != null) {
                    Platform.runLater(() -> webEngine.load(mapped));
                } else {
                    statusLabel.setText("无法打开该 CHM 链接：" + newUrl);
                }
                return;
            }
            if (isExternalUrl(newUrl)) {
                hostServices.showDocument(newUrl);
                statusLabel.setText("已在系统浏览器中打开外部链接");
                if (lastLocalUrl != null) {
                    Platform.runLater(() -> {
                        if (session != null && lastLocalUrl != null) {
                            webEngine.load(lastLocalUrl);
                        }
                    });
                }
            }
        });

        webEngine.titleProperty().addListener((obs, oldTitle, newTitle) -> updateWindowTitle());
    }

    private void recordHistory(String url) {
        if (historyIndex >= 0 && historyIndex < history.size()
                && url.equals(history.get(historyIndex))) {
            updateNavigationState();
            return;
        }
        if (historyIndex + 1 < history.size()
                && url.equals(history.get(historyIndex + 1))) {
            historyIndex++;
        } else {
            while (history.size() > historyIndex + 1) {
                history.remove(history.size() - 1);
            }
            history.add(url);
            historyIndex = history.size() - 1;
        }
        updateNavigationState();
    }

    private void updateNavigationState() {
        boolean hasSession = session != null;
        boolean canBack = hasSession && historyIndex > 0;
        boolean canForward = hasSession && historyIndex >= 0
                && historyIndex < history.size() - 1;
        boolean canHome = hasSession && session.getHomeUrl() != null;

        if (backButton != null) {
            backButton.setDisable(!canBack);
            backMenuItem.setDisable(!canBack);
            forwardButton.setDisable(!canForward);
            forwardMenuItem.setDisable(!canForward);
            homeButton.setDisable(!canHome);
            homeMenuItem.setDisable(!canHome);
            refreshButton.setDisable(!hasSession);
            refreshMenuItem.setDisable(!hasSession);
            closeMenuItem.setDisable(!hasSession);
        }
        if (searchButton != null) {
            searchButton.setDisable(!hasSession || searching);
        }
        updateBookmarkState();
    }

    private void updateBookmarkState() {
        if (bookmarkList == null) {
            return;
        }
        boolean hasSession = session != null;
        boolean hasSelection = bookmarkList.getSelectionModel().getSelectedItem() != null;
        if (addBookmarkButton != null) {
            addBookmarkButton.setDisable(!hasSession);
        }
        if (removeBookmarkButton != null) {
            removeBookmarkButton.setDisable(!hasSession || !hasSelection);
        }
        if (addBookmarkMenuItem != null) {
            addBookmarkMenuItem.setDisable(!hasSession);
        }
        if (removeBookmarkMenuItem != null) {
            removeBookmarkMenuItem.setDisable(!hasSession || !hasSelection);
        }
    }

    private void applyFileFilter() {
        if (fileItems == null || fileFilter == null) {
            return;
        }
        String needle = fileFilter.getText() == null
                ? "" : fileFilter.getText().trim().toLowerCase(Locale.ROOT);
        fileItems.setPredicate(item -> needle.isEmpty()
                || item.toLowerCase(Locale.ROOT).contains(needle));
    }

    private void openSelectedFile() {
        String path = filesList.getSelectionModel().getSelectedItem();
        if (path != null) {
            navigateToTarget(path);
        }
    }

    private void openSelectedSearchResult() {
        ChmSearchService.Hit hit = searchResults.getSelectionModel().getSelectedItem();
        if (hit != null && !hit.getPath().isEmpty()) {
            navigateToTarget(hit.getPath(), lastSearchQuery);
        }
    }

    private void startSearch() {
        if (session == null || searching || searchService == null) {
            return;
        }
        String query = searchField.getText() == null ? "" : searchField.getText().trim();
        if (query.isEmpty()) {
            searchResults.getItems().clear();
            searchModeLabel.setText("请输入关键词");
            searchField.requestFocus();
            return;
        }

        final ChmSession targetSession = session;
        final ChmSearchService service = searchService;
        searching = true;
        searchButton.setDisable(true);
        searchModeLabel.setText("正在搜索：“" + query + "” ...");
        statusLabel.setText("正在搜索：" + query);

        Task<ChmSearchService.Outcome> task = new Task<ChmSearchService.Outcome>() {
            @Override
            protected ChmSearchService.Outcome call() throws Exception {
                return service.search(query, ChmSearchService.DEFAULT_MAX_RESULTS,
                        () -> isCancelled());
            }
        };
        searchTask = task;
        task.setOnSucceeded(event -> {
            if (session != targetSession) {
                return;
            }
            searching = false;
            searchButton.setDisable(false);
            searchTask = null;
            ChmSearchService.Outcome outcome = task.getValue();
            lastSearchQuery = query;
            searchResults.getItems().setAll(outcome.getHits());
            int count = outcome.getHits().size();
            if (outcome.isCancelled()) {
                searchModeLabel.setText("搜索已取消");
                statusLabel.setText("搜索已取消");
            } else {
                String mode;
                if (outcome.isUsedBuiltInIndex()) {
                    mode = "内置索引";
                } else if (outcome.isIndexAvailable()) {
                    mode = "逐页扫描，内置索引无匹配";
                } else {
                    mode = "逐页扫描，该文档无内置索引";
                }
                searchModeLabel.setText("全文搜索（" + mode + "）：" + count + " 条结果");
                statusLabel.setText("搜索完成：" + count + " 条结果");
            }
            searchResults.setPlaceholder(new Label("没有找到匹配页面"));
            if (count > 0) {
                leftTabs.getSelectionModel().select(searchTab);
                searchResults.getSelectionModel().selectFirst();
            } else {
                leftTabs.getSelectionModel().select(searchTab);
            }
        });
        task.setOnFailed(event -> {
            if (session != targetSession) {
                return;
            }
            searching = false;
            searchButton.setDisable(false);
            searchTask = null;
            Throwable error = task.getException();
            searchModeLabel.setText("搜索失败");
            statusLabel.setText("搜索失败" + (error == null ? "" : "：" + error));
        });
        task.setOnCancelled(event -> {
            if (session != targetSession) {
                return;
            }
            searching = false;
            searchButton.setDisable(false);
            searchTask = null;
            searchModeLabel.setText("搜索已取消");
            statusLabel.setText("搜索已取消");
        });

        Thread thread = new Thread(task, "chm-search");
        thread.setDaemon(true);
        thread.start();
    }

    private void addCurrentBookmark() {
        if (session == null || bookmarkList == null) {
            return;
        }
        String url = webEngine.getLocation();
        if (url == null || !session.isLocalUrl(url)) {
            statusLabel.setText("当前页面无法添加书签");
            return;
        }
        String target = session.targetForUrl(url);
        if (target == null || target.isEmpty()) {
            return;
        }
        for (Bookmark existing : bookmarks) {
            if (existing.getTarget().equals(target)) {
                bookmarkList.getSelectionModel().select(existing);
                leftTabs.getSelectionModel().select(bookmarkTab);
                statusLabel.setText("该页面已在书签中");
                return;
            }
        }
        String title = webEngine.getTitle();
        if (title == null || title.trim().isEmpty()) {
            String lookup = target;
            int hash = lookup.indexOf('#');
            if (hash >= 0) {
                lookup = lookup.substring(0, hash);
            }
            try {
                title = session.getChm().getTitleOfObject(lookup);
            } catch (Exception ignored) {
                title = null;
            }
        }
        if (title == null || title.trim().isEmpty()) {
            title = target;
        }
        Bookmark bookmark = new Bookmark(title.trim(), target);
        bookmarks.add(bookmark);
        boolean saved = bookmarkStore.save(session.getPath().toString(), bookmarks);
        bookmarkList.getSelectionModel().select(bookmark);
        leftTabs.getSelectionModel().select(bookmarkTab);
        statusLabel.setText(saved ? "已添加书签：" + title
                : "书签已添加，但保存失败：" + bookmarkStore.getFile());
        updateBookmarkState();
    }

    private void removeSelectedBookmark() {
        if (session == null || bookmarkList == null) {
            return;
        }
        Bookmark selected = bookmarkList.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        bookmarks.remove(selected);
        boolean saved = bookmarkStore.save(session.getPath().toString(), bookmarks);
        statusLabel.setText(saved ? "已删除书签"
                : "书签已删除，但保存失败：" + bookmarkStore.getFile());
        updateBookmarkState();
    }

    private void openSelectedBookmark() {
        if (bookmarkList == null) {
            return;
        }
        Bookmark selected = bookmarkList.getSelectionModel().getSelectedItem();
        if (selected != null) {
            navigateToTarget(selected.getTarget());
        }
    }

    private void highlightPendingQuery() {
        String query = pendingHighlightQuery;
        pendingHighlightQuery = null;
        if (query == null || query.trim().isEmpty()) {
            return;
        }
        List<String> terms = ChmSearchService.parseTerms(query);
        if (terms.isEmpty()) {
            return;
        }
        StringBuilder array = new StringBuilder("[");
        for (int i = 0; i < terms.size(); i++) {
            if (i > 0) {
                array.append(',');
            }
            array.append(jsString(terms.get(i)));
        }
        array.append(']');

        String script = "(function(){"
                + "if(!document.body)return;"
                + "var terms=" + array + ";"
                + "if(!terms.length)return;"
                + "var esc=function(t){return t.replace(/[.*+?^${}()|[\\]\\\\]/g,'\\\\$&');};"
                + "var re=new RegExp(terms.map(esc).join('|'),'gi');"
                + "var walker=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT,null,false);"
                + "var nodes=[];while(walker.nextNode())nodes.push(walker.currentNode);"
                + "var first=null;"
                + "for(var i=0;i<nodes.length;i++){"
                + "var node=nodes[i];var parent=node.parentNode;if(!parent)continue;"
                + "var pn=parent.nodeName?parent.nodeName.toLowerCase():'';"
                + "if(pn==='script'||pn==='style'||pn==='noscript')continue;"
                + "var text=node.nodeValue;re.lastIndex=0;if(!re.test(text))continue;"
                + "re.lastIndex=0;var frag=document.createDocumentFragment();var last=0;var m;"
                + "while((m=re.exec(text))!==null){"
                + "if(m[0].length===0){re.lastIndex++;continue;}"
                + "if(m.index>last)frag.appendChild(document.createTextNode(text.slice(last,m.index)));"
                + "var mark=document.createElement('mark');"
                + "mark.style.backgroundColor='#ffe066';mark.style.color='inherit';"
                + "mark.appendChild(document.createTextNode(m[0]));frag.appendChild(mark);"
                + "if(!first)first=mark;last=m.index+m[0].length;}"
                + "if(last<text.length)frag.appendChild(document.createTextNode(text.slice(last)));"
                + "parent.replaceChild(frag,node);}"
                + "if(first)first.scrollIntoView(true);"
                + "})();";
        try {
            webEngine.executeScript(script);
        } catch (Exception ignored) {
            // highlighting is best effort
        }
    }

    private static String jsString(String value) {
        StringBuilder sb = new StringBuilder(value.length() + 2);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\':
                    sb.append("\\\\");
                    break;
                case '"':
                    sb.append("\\\"");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                case '\u2028':
                    sb.append("\\u2028");
                    break;
                case '\u2029':
                    sb.append("\\u2029");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    private void chooseAndOpen() {
        if (opening) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("打开 CHM 文件");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("CHM 帮助文档 (*.chm)", "*.chm", "*.CHM"));
        File dir = new File(System.getProperty("user.home", "."));
        if (dir.isDirectory()) {
            chooser.setInitialDirectory(dir);
        }
        File file = chooser.showOpenDialog(stage);
        if (file != null) {
            openChm(file.toPath());
        }
    }

    private void openChm(Path path) {
        if (opening || !Files.isRegularFile(path)) {
            return;
        }
        opening = true;
        openButton.setDisable(true);
        openMenuItem.setDisable(true);
        statusLabel.setText("正在打开 " + path.getFileName() + " ...");

        Task<ChmSession> task = new Task<ChmSession>() {
            @Override
            protected ChmSession call() throws Exception {
                return new ChmSession(path);
            }
        };
        task.setOnSucceeded(event -> {
            opening = false;
            openButton.setDisable(false);
            openMenuItem.setDisable(false);
            installSession(task.getValue());
        });
        task.setOnFailed(event -> {
            opening = false;
            openButton.setDisable(false);
            openMenuItem.setDisable(false);
            statusLabel.setText("打开失败");
            Throwable error = task.getException();
            showError("无法打开 CHM", error == null ? "未知错误" : String.valueOf(error));
        });

        Thread thread = new Thread(task, "chm-open");
        thread.setDaemon(true);
        thread.start();
    }

    private void installSession(ChmSession newSession) {
        closeSessionInternal(false);
        session = newSession;
        searchService = new ChmSearchService(session);
        history.clear();
        historyIndex = -1;
        lastLocalUrl = null;
        pendingHighlightQuery = null;

        ChmTopicsTree tocRoot = null;
        try {
            tocRoot = session.getTopicsTree();
        } catch (Exception e) {
            statusLabel.setText("目录解析失败：" + e);
        }
        if (tocRoot != null) {
            TreeItem<ChmTopicsTree> rootItem = buildTocItem(tocRoot);
            rootItem.setExpanded(true);
            tocTree.setRoot(rootItem);
        } else {
            tocTree.setRoot(null);
        }

        List<ChmIndexEntry> indexEntries = session.getKeywordIndex();
        if (!indexEntries.isEmpty()) {
            TreeItem<ChmIndexEntry> indexRoot = new TreeItem<>(new ChmIndexEntry("", ""));
            for (ChmIndexEntry entry : indexEntries) {
                indexRoot.getChildren().add(buildIndexItem(entry));
            }
            indexRoot.setExpanded(true);
            indexTree.setRoot(indexRoot);
            indexEmptyLabel.setVisible(false);
        } else {
            indexTree.setRoot(null);
            indexEmptyLabel.setVisible(true);
        }

        allFiles.setAll(session.listEntries());
        applyFileFilter();
        fileFilter.clear();

        bookmarks.setAll(bookmarkStore.load(session.getPath().toString()));
        updateBookmarkState();

        searchField.clear();
        searchResults.getItems().clear();
        searchResults.setPlaceholder(new Label("输入关键词开始全文搜索"));
        lastSearchQuery = "";
        searchModeLabel.setText(session.hasBuiltInFullTextIndex()
                ? "全文搜索：使用内置索引（无结果时逐页扫描）"
                : "全文搜索：逐页扫描（该 CHM 无内置索引）");
        searchButton.setDisable(false);

        if (tocRoot != null) {
            leftTabs.getSelectionModel().select(tocTab);
        } else if (!indexEntries.isEmpty()) {
            leftTabs.getSelectionModel().select(indexTab);
        } else {
            leftTabs.getSelectionModel().select(filesTab);
        }

        String homeUrl = session.getHomeUrl();
        if (homeUrl == null) {
            statusLabel.setText("已打开，但文档中没有 HTML 页面");
            loadWelcome();
        } else {
            lastLocalUrl = homeUrl;
            webEngine.load(homeUrl);
        }

        updateWindowTitle();
        updateNavigationState();
    }

    private TreeItem<ChmIndexEntry> buildIndexItem(ChmIndexEntry node) {
        TreeItem<ChmIndexEntry> item = new TreeItem<>(node);
        for (ChmIndexEntry child : node.getChildren()) {
            item.getChildren().add(buildIndexItem(child));
        }
        return item;
    }

    private TreeItem<ChmTopicsTree> buildTocItem(ChmTopicsTree node) {
        TreeItem<ChmTopicsTree> item = new TreeItem<>(node);
        if (node.children != null) {
            for (ChmTopicsTree child : node.children) {
                item.getChildren().add(buildTocItem(child));
            }
        }
        return item;
    }

    private void closeSessionInternal(boolean showWelcome) {
        if (searchTask != null) {
            searchTask.cancel();
            searchTask = null;
        }
        searching = false;
        if (session != null) {
            try {
                session.close();
            } catch (Exception ignored) {
                // best effort
            }
        }
        session = null;
        searchService = null;
        history.clear();
        historyIndex = -1;
        lastLocalUrl = null;
        pendingHighlightQuery = null;
        if (tocTree != null) {
            tocTree.setRoot(null);
        }
        if (indexTree != null) {
            indexTree.setRoot(null);
        }
        if (indexEmptyLabel != null) {
            indexEmptyLabel.setVisible(false);
        }
        if (allFiles != null) {
            allFiles.clear();
        }
        if (bookmarkList != null) {
            bookmarks.clear();
        }
        if (searchResults != null) {
            searchResults.getItems().clear();
            searchResults.setPlaceholder(new Label("输入关键词开始全文搜索"));
        }
        if (searchField != null) {
            searchField.clear();
        }
        if (searchModeLabel != null) {
            searchModeLabel.setText("全文搜索");
        }
        if (searchButton != null) {
            searchButton.setDisable(true);
        }
        if (pageLabel != null) {
            pageLabel.setText("");
        }
        updateBookmarkState();
        if (showWelcome) {
            loadWelcome();
            statusLabel.setText("就绪");
        }
        updateWindowTitle();
        updateNavigationState();
    }

    private void navigateToTarget(String target) {
        navigateToTarget(target, null);
    }

    private void navigateToTarget(String target, String highlightQuery) {
        if (session == null || target == null) {
            return;
        }
        String value = target.trim();
        if (value.isEmpty()) {
            return;
        }
        if (isEmbeddedChmUrl(value)) {
            String mapped = mapEmbeddedChmUrl(value);
            if (mapped != null) {
                pendingHighlightQuery = highlightQuery;
                webEngine.load(mapped);
            } else {
                statusLabel.setText("无法打开该 CHM 链接：" + value);
            }
            return;
        }
        if (isExternalUrl(value)) {
            hostServices.showDocument(value);
            return;
        }
        if (!value.startsWith("/")) {
            value = "/" + value;
        }
        pendingHighlightQuery = highlightQuery;
        webEngine.load(session.urlFor(value));
    }

    private void goBack() {
        if (session != null && historyIndex > 0) {
            pendingHighlightQuery = null;
            historyIndex--;
            webEngine.load(history.get(historyIndex));
        }
    }

    private void goForward() {
        if (session != null && historyIndex >= 0 && historyIndex < history.size() - 1) {
            pendingHighlightQuery = null;
            historyIndex++;
            webEngine.load(history.get(historyIndex));
        }
    }

    private void goHome() {
        if (session != null && session.getHomeUrl() != null) {
            pendingHighlightQuery = null;
            webEngine.load(session.getHomeUrl());
        }
    }

    private void refresh() {
        if (session != null) {
            pendingHighlightQuery = null;
            webEngine.reload();
        }
    }

    private void zoomBy(double delta) {
        setZoom(webView.getZoom() + delta);
    }

    private void setZoom(double zoom) {
        double clamped = Math.max(0.5, Math.min(2.0, Math.round(zoom * 10.0) / 10.0));
        webView.setZoom(clamped);
        zoomLabel.setText(Math.round(clamped * 100) + "%");
    }

    private void setBusy(boolean value) {
        if (busy != null) {
            busy.setVisible(value);
        }
    }

    private void updatePageLabel(String url) {
        if (session == null || url == null || pageLabel == null) {
            return;
        }
        String path = session.isLocalUrl(url) ? session.targetForUrl(url) : url;
        pageLabel.setText(path);
    }

    private void updateWindowTitle() {
        StringBuilder title = new StringBuilder("CHM 阅读器");
        if (session != null) {
            String documentTitle = session.getChm().getTitle();
            if (documentTitle == null || documentTitle.trim().isEmpty()) {
                documentTitle = webEngine.getTitle();
            }
            if (documentTitle != null && !documentTitle.trim().isEmpty()) {
                title.append(" - ").append(documentTitle);
            }
        }
        stage.setTitle(title.toString());
    }

    private static boolean isEmbeddedChmUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.startsWith("ms-its:") || lower.startsWith("mk:@msitstore:");
    }

    private static boolean isExternalUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://")
                || lower.startsWith("mailto:");
    }

    private String mapEmbeddedChmUrl(String url) {
        if (session == null) {
            return null;
        }
        int index = url.indexOf("::/");
        if (index < 0) {
            index = url.indexOf("::\\");
        }
        if (index < 0) {
            return null;
        }
        String target = url.substring(index + 3).replace('\\', '/');
        if (!target.startsWith("/")) {
            target = "/" + target;
        }
        int hash = target.indexOf('#');
        String lookup = hash >= 0 ? target.substring(0, hash) : target;
        if (session.getChm().resolveObject(lookup) == null) {
            return null;
        }
        return session.urlFor(target);
    }

    /**
     * Rewrites help links such as {@code ms-its:foo.chm::/page.htm} to the
     * loopback server URLs, so links inside the page work on the first click.
     */
    private void rewriteSpecialLinks() {
        if (session == null) {
            return;
        }
        String base = session.getBaseUrl();
        String script = "(function(){var base='" + base + "';"
                + "function fix(u){if(!u)return u;var l=u.toLowerCase();"
                + "if(l.indexOf('ms-its:')===0||l.indexOf('mk:@msitstore:')===0){"
                + "var p=l.indexOf('::/');if(p>=0){var t=u.substring(p+3).replace(/\\\\/g,'/');"
                + "if(t.charAt(0)!=='/')t='/'+t;return base+t;}}return u;}"
                + "var es=document.querySelectorAll('a[href],area[href],iframe[src],frame[src],img[src]');"
                + "for(var i=0;i<es.length;i++){var e=es[i];var n=e.hasAttribute('href')?'href':'src';"
                + "var v=e.getAttribute(n);var f=fix(v);if(f!==v)e.setAttribute(n,f);}}())";
        try {
            webEngine.executeScript(script);
        } catch (Exception ignored) {
            // page might not have a DOM yet
        }
    }

    private void loadWelcome() {
        String html = "<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"UTF-8\">"
                + "<style>body{font-family:'Microsoft YaHei','Segoe UI',sans-serif;color:#243447;"
                + "background:#f7f9fc;margin:0;padding:48px 56px;}h1{font-size:28px;margin:0 0 12px;}"
                + "p{line-height:1.8;color:#4a5a70;}code{background:#eef2f8;padding:1px 5px;border-radius:3px;}"
                + ".box{max-width:680px;margin:0 auto;background:#fff;border:1px solid #e3e9f2;"
                + "border-radius:8px;padding:34px 40px;box-shadow:0 4px 18px rgba(30,60,100,.06);}"
                + "li{margin:6px 0;line-height:1.7;}</style></head><body><div class=\"box\">"
                + "<h1>CHM 阅读器</h1>"
                + "<p>点击工具栏的 <b>打开 CHM</b>（或按 <code>Ctrl+O</code>）选择一个 <code>.chm</code> 帮助文档。</p>"
                + "<ul><li>左侧“目录”和“索引”显示文档的大纲与关键字索引，点击即可跳转</li>"
                + "<li>左侧“搜索”提供全文搜索：有内置索引时优先使用，否则逐页扫描</li>"
                + "<li>左侧“书签”保存常用页面，按 <code>Ctrl+D</code> 可把当前页加入书签</li>"
                + "<li>左侧“文件”列出文档内的所有文件，双击打开，可按名称筛选</li>"
                + "<li>把 <code>.chm</code> 文件放入程序目录下的 <code>chm</code> 目录，启动时会自动打开其中第一个 CHM</li>"
                + "<li>工具栏支持后退、前进、首页、刷新，以及缩放</li></ul>"
                + "</div></body></html>";
        webEngine.loadContent(html, "text/html");
    }

    private void showAbout() {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.initOwner(stage);
        alert.setTitle("关于");
        alert.setHeaderText("CHM 阅读器");
        alert.setContentText("超越科技V1.0  yolo");
        alert.showAndWait();
    }

    private void showLicense() {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.initOwner(stage);
        alert.setTitle("开源许可与商业授权");
        alert.setHeaderText("CHM 阅读器 · 双许可");
        alert.getDialogPane().setPrefWidth(560);
        alert.setContentText(
                "Copyright (c) 2026 Yolo Zhang\n\n"
                + "本程序采用双许可模式：\n"
                + "1. GNU GPL v3.0 only（GPL-3.0-only）开源许可；\n"
                + "2. 作者提供的商业许可。\n\n"
                + "GPL-3.0-only 允许商业使用，但必须遵守 GPL 义务"
                + "（例如分发时提供对应源代码）。\n"
                + "如果商业使用无法满足 GPL-3.0-only 的义务，必须事先取得作者 "
                + "Yolo Zhang 的书面商业授权。\n"
                + "商业授权联系：zylzyl2006@163.com\n\n"
                + "本程序不提供任何担保。\n"
                + "完整协议见程序目录中的 LICENSE 和 COMMERCIAL-LICENSE.md。");
        alert.showAndWait();
    }

    private void showError(String header, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(stage);
        alert.setTitle("错误");
        alert.setHeaderText(header);
        alert.setContentText(message);
        alert.showAndWait();
    }

    @Override
    public void stop() {
        closeSessionInternal(false);
    }
}
