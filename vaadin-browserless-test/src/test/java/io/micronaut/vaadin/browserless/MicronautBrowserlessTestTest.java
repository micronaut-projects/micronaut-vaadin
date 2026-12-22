package io.micronaut.vaadin.browserless;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.page.ExtendedClientDetails;
import com.vaadin.flow.server.VaadinRequest;
import com.vaadin.flow.server.UIInitEvent;
import com.vaadin.flow.server.VaadinService;
import com.vaadin.flow.server.VaadinSession;
import io.micronaut.context.ApplicationContext;
import io.micronaut.context.annotation.Property;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.browserless.app.GreetingService;
import io.micronaut.vaadin.browserless.app.HelloView;
import io.micronaut.vaadin.browserless.app.LayoutState;
import io.micronaut.vaadin.browserless.app.MainLayout;
import io.micronaut.vaadin.browserless.app.OtherView;
import io.micronaut.vaadin.browserless.app.PlainView;
import io.micronaut.vaadin.browserless.app.SessionState;
import io.micronaut.vaadin.browserless.app.UiCounter;
import io.micronaut.vaadin.browserless.app.WizardState;
import io.micronaut.vaadin.browserless.app.WizardView;
import io.micronaut.vaadin.MicronautInstantiator;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

@MicronautTest
@Property(name = "vaadin.heartbeat-interval", value = "123")
class MicronautBrowserlessTestTest extends MicronautBrowserlessTest {

    @Inject
    ApplicationContext context;

    @Test
    void viewsReceiveDependencyInjection() {
        HelloView view = navigate(HelloView.class);
        assertEquals(getApplicationContext().getBean(GreetingService.class).greet("Micronaut"), view.getGreeting().getText());
        assertInstanceOf(MicronautInstantiator.class, VaadinService.getCurrent().getInstantiator());
    }

    @Test
    void uiScopedBeansLiveAsLongAsTheUI() {
        HelloView view = navigate(HelloView.class);
        test(find(Button.class).single()).click();
        test(find(Button.class).single()).click();
        assertEquals("2", view.getCount().getText());
        assertSame(view.getCounter(), getApplicationContext().getBean(UiCounter.class));

        // navigating to the current route keeps the view, so leave it first
        navigate(OtherView.class);
        HelloView again = navigate(HelloView.class);
        assertNotSame(view, again);
        assertSame(view.getCounter(), again.getCounter());
    }

    @Test
    void sessionScopedBeansLiveAsLongAsTheSession() {
        HelloView view = navigate(HelloView.class);
        assertSame(view.getSession(), getApplicationContext().getBean(SessionState.class));
        assertEquals(view.getSession().getId(), navigate(HelloView.class).getSession().getId());
    }

    @Test
    void routeScopedBeansAreDestroyedWhenTheirOwnerLeavesTheNavigationChain() {
        WizardView wizard = navigate(WizardView.class);
        WizardState state = wizard.getState();
        int destroyed = WizardState.DESTROYED.get();

        navigate(OtherView.class);
        assertEquals(destroyed + 1, WizardState.DESTROYED.get());

        assertNotSame(state, navigate(WizardView.class).getState());
    }

    @Test
    void aRerouteBackToTheOwnerKeepsItsRouteScopedBeans() {
        WizardState state = navigate(WizardView.class).getState();
        int destroyed = WizardState.DESTROYED.get();

        // the bounce view reroutes back to the wizard, once the navigation left it
        WizardView wizard = navigate("bounce", WizardView.class);
        assertSame(state, wizard.getState());
        assertEquals(destroyed, WizardState.DESTROYED.get());
    }

    @Test
    void twoOpenUIsOfOneWindowKeepTheirOwnRouteScopedBeans() {
        UI first = UI.getCurrent();
        nameWindow(first, "shared");
        WizardState firstState = navigate(WizardView.class).getState();
        int destroyed = WizardState.DESTROYED.get();

        // a duplicated tab: a second UI with the same window name, while the first is open
        UI second = openUI();
        try {
            nameWindow(second, "shared");
            WizardState secondState = second.navigate(WizardView.class).orElseThrow().getState();
            assertNotSame(firstState, secondState);
            second.navigate(OtherView.class);
            assertEquals(destroyed + 1, WizardState.DESTROYED.get());
        } finally {
            UI.setCurrent(first);
        }
        assertSame(firstState, context.getBean(WizardState.class));
        assertEquals(destroyed + 1, WizardState.DESTROYED.get());
    }

    @Test
    void aWindowNameArrivingLateKeepsTheBeansTheViewUses() {
        UI current = UI.getCurrent();
        try {
            // the previous page of the window left its beans
            UI previous = openUI();
            nameWindow(previous, "late");
            previous.navigate(WizardView.class).orElseThrow();
            closeUI(previous);

            UI ui = openUI();
            WizardState state = ui.navigate(WizardView.class).orElseThrow().getState();
            int destroyed = WizardState.DESTROYED.get();
            nameWindow(ui, "late");
            assertSame(state, context.getBean(WizardState.class));
            assertSame(state, context.getBean(WizardState.class));
            // the bean the previous page left is destroyed once
            assertEquals(destroyed + 1, WizardState.DESTROYED.get());
            ui.navigate(OtherView.class);
            assertEquals(destroyed + 2, WizardState.DESTROYED.get());
        } finally {
            UI.setCurrent(current);
        }
    }

    @Test
    void aWindowNameArrivingAfterTheLastLookupKeepsTheBeansForTheReloadedPage() {
        UI current = UI.getCurrent();
        try {
            UI ui = openUI();
            WizardState draft = ui.navigate(WizardView.class).orElseThrow().getState();
            int destroyed = WizardState.DESTROYED.get();
            // the window name arrives, and the page reloads before any other lookup
            nameWindow(ui, "draft");
            closeUI(ui);
            assertEquals(destroyed, WizardState.DESTROYED.get());

            UI reloaded = openUI();
            nameWindow(reloaded, "draft");
            assertSame(draft, reloaded.navigate(WizardView.class).orElseThrow().getState());
            assertEquals(destroyed, WizardState.DESTROYED.get());
        } finally {
            UI.setCurrent(current);
        }
    }

    @Test
    void aPageOutsideTheWizardDoesNotTakeOverTheWizardBeansOfThePreviousPage() {
        UI current = UI.getCurrent();
        try {
            UI previous = openUI();
            nameWindow(previous, "away");
            WizardState left = previous.navigate(WizardView.class).orElseThrow().getState();
            closeUI(previous);

            // the next page navigates to a view with no route-scoped beans in its whole chain before its window name arrives
            UI ui = openUI();
            ui.navigate(PlainView.class).orElseThrow();
            int destroyed = WizardState.DESTROYED.get();
            nameWindow(ui, "away");
            assertNotSame(left, context.getBean(WizardState.class));
            // the bean of the wizard the previous page left is destroyed
            assertEquals(destroyed + 1, WizardState.DESTROYED.get());
        } finally {
            UI.setCurrent(current);
        }
    }

    @Test
    void routeScopedBeansOwnedByALayoutSurviveNavigationUnderIt() {
        navigate(HelloView.class);
        LayoutState state = layout().getState();
        navigate(OtherView.class);
        assertSame(state, layout().getState());
    }

    @Test
    void vaadinInitParametersComeFromTheConfiguration() {
        assertEquals(123, VaadinService.getCurrent().getDeploymentConfiguration().getHeartbeatInterval());
    }

    private static UI openUI() {
        VaadinSession session = VaadinSession.getCurrent();
        // an id of its own: the UI of the test, which the session does not list, has one too
        UI test = UI.getCurrent();
        int id = session.getNextUIid();
        while (session.getUIById(id) != null || test != null && test.getUIId() == id) {
            id = session.getNextUIid();
        }
        UI ui = new UI();
        ui.getInternals().setSession(session);
        ui.doInit(VaadinRequest.getCurrent(), id, "ROOT");
        session.addUI(ui);
        VaadinService.getCurrent().getEventBus().fireEvent(new UIInitEvent(ui, VaadinService.getCurrent()));
        UI.setCurrent(ui);
        return ui;
    }

    private static void closeUI(UI ui) {
        ui.close();
        ui.getSession().removeUI(ui);
    }

    private static void nameWindow(UI ui, String name) {
        ui.getInternals().setExtendedClientDetails(new ExtendedClientDetails(ui, null, null, null, null, null, null, null,
            null, null, null, null, null, null, null, name, null, null, null));
    }

    private static MainLayout layout() {
        return UI.getCurrent().getInternals().getActiveRouterTargetsChain().stream()
            .filter(MainLayout.class::isInstance)
            .map(MainLayout.class::cast)
            .findFirst()
            .orElseThrow();
    }
}
