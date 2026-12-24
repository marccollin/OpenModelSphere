package org.modelsphere.distribution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.swing.JDialog;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.modelsphere.jack.baseDb.db.Db;
import org.modelsphere.jack.baseDb.db.DbEnumeration;
import org.modelsphere.jack.baseDb.db.DbObject;
import org.modelsphere.jack.baseDb.db.DbProject;
import org.modelsphere.jack.plugins.Plugin;
import org.modelsphere.jack.plugins.PluginDescriptor;
import org.modelsphere.jack.plugins.PluginMgr;
import org.modelsphere.jack.plugins.PluginsRegistry;
import org.modelsphere.jack.srtool.Splash;
import org.modelsphere.jack.srtool.DefaultMainFrame;
import org.modelsphere.jack.srtool.forward.EditionCode;
import org.modelsphere.jack.srtool.forward.JackForwardEngineeringPlugin;
import org.modelsphere.sms.Application;
import org.modelsphere.sms.MainFrame;
import org.modelsphere.sms.db.DbSMSDiagram;
import org.modelsphere.sms.or.db.DbORDataModel;

/**
 * Starts the real application once, then uses it as a user would. Needs a display: on a server, run
 * it with Xvfb. Any unexpected dialog or uncaught exception fails the current test.
 */
class ApplicationTest {
    private static final List<String> problems = new CopyOnWriteArrayList<>();
    // Dialogs of a first start, in this order (the tests run in English, with new preferences)
    private static final List<String> STARTUP_DIALOGS = List.of("Licenses", "Model Creation Wizard");
    private static final List<String> openedDialogs = new CopyOnWriteArrayList<>();
    private static MainFrame frame;

    @BeforeAll
    static void startApplication() throws Exception {
        assertFalse(GraphicsEnvironment.isHeadless(),
                "These tests need a display. On a server, start them with xvfb-run.");
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> problems.add(stackTrace(error)));
        Toolkit.getDefaultToolkit().addAWTEventListener(ApplicationTest::closeDialog,
                AWTEvent.WINDOW_EVENT_MASK);

        Application.main(new String[0]);

        // The wizard is the last step of the startup
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        while (!openedDialogs.containsAll(STARTUP_DIALOGS) && System.nanoTime() < end)
            Thread.sleep(100);
        assertTrue(openedDialogs.containsAll(STARTUP_DIALOGS),
                () -> "The application did not finish starting. Dialogs: " + openedDialogs
                        + ", problems: " + problems);
        frame = onEventThread(MainFrame::getSingleton);
    }

    /** Dialogs are modal: close them so that the tests go on, and report the unexpected ones. */
    private static void closeDialog(AWTEvent event) {
        if (event.getID() != WindowEvent.WINDOW_OPENED || !(event.getSource() instanceof JDialog dialog))
            return;
        if (dialog instanceof Splash)
            return; // closed by the application
        openedDialogs.add(String.valueOf(dialog.getTitle()));
        if (!STARTUP_DIALOGS.contains(dialog.getTitle()))
            problems.add("Unexpected dialog \"" + dialog.getTitle() + "\": " + text(dialog));
        SwingUtilities.invokeLater(dialog::dispose);
    }

    @AfterEach
    void noProblem() throws Exception {
        onEventThread(() -> null); // let pending events finish
        List<String> found = new ArrayList<>(problems);
        problems.clear();
        assertTrue(found.isEmpty(), () -> String.join("\n", found));
    }

    @Test
    void showsMainWindow() throws Exception {
        assertTrue(onEventThread(frame::isShowing));
        assertTrue(onEventThread(() -> frame.getJMenuBar().getMenuCount()) > 0);
    }

    @Test
    void loadsAllPlugins() throws Exception {
        List<String> failures = new ArrayList<>();
        List<String> locations = new ArrayList<>();
        onEventThread(() -> {
            PluginMgr manager = PluginMgr.getSingleInstance();
            for (PluginDescriptor plugin : manager.getPluginsRegistry().getAllPlugins()) {
                try {
                    if (!manager.isValid(plugin))
                        failures.add(plugin.getClassName() + ": " + plugin.getStatusText());
                    Class<? extends Plugin> type = plugin.getPluginClass();
                    // Most plugins are only created when they are first used
                    if (plugin.getContext().getInstance() == null)
                        type.getDeclaredConstructor().newInstance();
                    locations.add(type.getProtectionDomain().getCodeSource().getLocation().getPath());
                } catch (Exception | LinkageError error) {
                    failures.add(plugin.getClassName() + ": " + stackTrace(error));
                }
            }
            return null;
        });
        assertTrue(failures.isEmpty(), () -> String.join("\n", failures));

        // Every jar of the distribution must provide at least one plugin
        try (Stream<Path> files = Files.list(Path.of("plugins"))) {
            List<String> unused = files.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(".jar"))
                    .map(name -> name.substring(0, name.length() - ".jar".length()))
                    .filter(name -> locations.stream().noneMatch(
                            place -> place.contains("/" + name + ".jar") || place.contains("/" + name + "/")))
                    .sorted().toList();
            assertEquals(List.of(), unused, () -> "Jars without any loaded plugin. Loaded: " + locations);
        }
    }

    static List<Path> models() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("examples"))) {
            return files.filter(file -> file.toString().endsWith(".sms")).sorted().toList();
        }
    }

    @ParameterizedTest
    @MethodSource("models")
    void savesAndReopensModel(Path model, @TempDir Path folder) throws Exception {
        Path copy = folder.resolve("copy.sms");
        List<String> before = withProject(model, project -> {
            List<String> content = describe(project);
            save(project, copy);
            return content;
        });
        assertTrue(before.size() > 10, () -> "The model looks empty: " + before);
        assertEquals(before, withProject(copy, ApplicationTest::describe));
    }

    @ParameterizedTest
    @MethodSource("models")
    void drawsDiagrams(Path model) throws Exception {
        int count = withProject(model, project -> {
            List<DbObject> diagrams = find(project, DbSMSDiagram.class);
            for (DbObject diagram : diagrams) {
                JInternalFrame window;
                diagram.getDb().beginReadTrans();
                try {
                    window = frame.addDiagramInternalFrame(diagram);
                } finally {
                    diagram.getDb().commitTrans();
                }
                assertNotNull(window);
                BufferedImage image = new BufferedImage(1000, 700, BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics = image.createGraphics();
                window.setSize(1000, 700);
                window.validate();
                window.paint(graphics);
                graphics.dispose();
            }
            return diagrams.size();
        });
        assertTrue(count > 0, "No diagram in " + model);
    }

    @Test
    void generatesSql() throws Exception {
        Path model = Path.of("examples", "data modeling", "Relational Style.sms");
        String sql = withProject(model, project -> {
            JackForwardEngineeringPlugin generator = (JackForwardEngineeringPlugin) createPlugin(
                    "org.modelsphere.plugins.ansi.forward.GenericDDLForwardEngineeringPlugin");
            StringWriter output = new StringWriter();
            for (DbObject dataModel : find(project, DbORDataModel.class)) {
                project.getDb().beginReadTrans();
                try {
                    generator.getRuleOf(dataModel).expand(output, dataModel);
                } finally {
                    project.getDb().commitTrans();
                }
            }
            return EditionCode.processEditionCode(output.toString());
        });
        assertTrue(sql.contains("CREATE TABLE COMPAGNIE"), sql);
        assertTrue(sql.contains("CREATE TABLE EMPLOY\u00e9"), sql); // accents are kept
        assertTrue(sql.contains("ID INTEGER NOT NULL"), sql);
        assertFalse(sql.contains("$n"), sql);
    }

    // ---- helpers ----

    private interface ProjectAction<T> {
        T run(DbProject project) throws Exception;
    }

    private static <T> T withProject(Path file, ProjectAction<T> action) throws Exception {
        return onEventThread(() -> {
            DbProject project = frame.doOpenFromFile(file.toAbsolutePath().toString());
            assertNotNull(project, () -> "Cannot open " + file + ": " + problems);
            try {
                return action.run(project);
            } finally {
                frame.closeProject(project);
            }
        });
    }

    // The public "save" methods open a file chooser: call the method that writes the file
    private static void save(DbProject project, Path file) throws Exception {
        Method method = DefaultMainFrame.class.getDeclaredMethod("saveProjectInSerializedFormat",
                String.class, DbProject.class);
        method.setAccessible(true);
        method.invoke(frame, file.toString(), project);
    }

    private static Plugin createPlugin(String className) {
        PluginsRegistry registry = PluginMgr.getSingleInstance().getPluginsRegistry();
        PluginDescriptor descriptor = registry.getPluginInfo(className);
        assertNotNull(descriptor, "Plugin not found: " + className);
        List<? extends Plugin> plugins = registry.getActivePluginInstances(descriptor.getPluginClass());
        assertFalse(plugins.isEmpty(), "Plugin not started: " + className);
        return plugins.get(0);
    }

    /** One line per object of the model: its class and its name. */
    private static List<String> describe(DbProject project) throws Exception {
        List<String> lines = new ArrayList<>();
        Db db = project.getDb();
        List<DbObject> objects = find(project, DbObject.class);
        db.beginReadTrans();
        try {
            for (DbObject object : objects)
                lines.add(object.getClass().getSimpleName() + ": " + object.getName());
        } finally {
            db.commitTrans();
        }
        return lines;
    }

    private static List<DbObject> find(DbProject project, Class<?> type) throws Exception {
        List<DbObject> found = new ArrayList<>();
        Db db = project.getDb();
        db.beginReadTrans();
        try {
            DbEnumeration objects = project.componentTree(null);
            while (objects.hasMoreElements()) {
                DbObject object = objects.nextElement();
                if (type.isInstance(object))
                    found.add(object);
            }
            objects.close();
        } finally {
            db.commitTrans();
        }
        return found;
    }

    private static <T> T onEventThread(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        SwingUtilities.invokeLater(task);
        return task.get(60, TimeUnit.SECONDS);
    }

    private static String text(Container container) {
        StringBuilder text = new StringBuilder();
        for (Component component : container.getComponents()) {
            if (component instanceof JLabel label && label.getText() != null)
                text.append(label.getText()).append(' ');
            else if (component instanceof JTextComponent area)
                text.append(area.getText()).append(' ');
            else if (component instanceof Container child)
                text.append(text(child));
        }
        return text.toString();
    }

    private static String stackTrace(Throwable error) {
        StringWriter text = new StringWriter();
        error.printStackTrace(new PrintWriter(text));
        return text.toString();
    }
}
