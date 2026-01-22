package com.evalart.automation;

import com.evalart.automation.core.DriverFactory;
import com.evalart.automation.pages.LoginPage;
import com.evalart.automation.pages.MatrixPage;
import com.evalart.automation.pages.SuccessPage;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.WebDriver;
import org.testng.Assert;
import org.testng.annotations.*;

public class EvalartMatrixFlowTest {

    private WebDriver driver;

    private static final String URL  = "https://tasks.evalartapp.com/automatization/";
    private static final String USER = "1212665";
    private static final String PASS = "10df2f32286b7120My0zLTU2NjIxMjE=30e0c83e6c29f1c3";

    @BeforeClass
    public void setup() { driver = DriverFactory.create(); }

    @AfterClass(alwaysRun = true)
    public void tearDown() { if (driver != null) driver.quit(); }

    @Test
    public void question2_flow_withRestartOnError() {
        String finalHash = runWithRestartOnError();
        System.out.println("\n==============================");
        System.out.println("HASH DE ÉXITO Q2: " + finalHash);
        System.out.println("==============================\n");
        Assert.assertNotNull(finalHash);
        Assert.assertFalse(finalHash.isBlank(), "El hash no debería venir vacío");
    }

    private String runWithRestartOnError() {
        int attempts = 0;
        while (true) {
            attempts++;
            try {
                // Login
                LoginPage login = new LoginPage(driver);
                login.goTo(URL);
                login.login(USER, PASS);

                MatrixPage matrix = new MatrixPage(driver);
                if (!matrix.isLoaded()) throw new TimeoutException("No cargó la matriz tras login.");

                // En este reto son entre 10 y 14 ciclos. Repetimos hasta ver éxito.
                for (int safety=0; safety<20; safety++) {
                    matrix.solveOneCycle();
                    matrix.waitNextCycleOrSuccess(0); // solo espera cambio/redibujo/éxito

                    // ¿ya estamos en éxito?
                    if (!matrix.isLoaded()) break;
                }

                // Éxito
                SuccessPage success = new SuccessPage(driver);
                long t0 = System.currentTimeMillis();
                while (!success.isOnSuccess() && System.currentTimeMillis() - t0 < 20000) {
                    try { Thread.sleep(250); } catch (InterruptedException ignored) {}
                }
                if (!success.isOnSuccess()) throw new TimeoutException("No llegó a la página de éxito al final de los ciclos.");
                return success.getHash();

            } catch (Exception e) {
                System.err.println("Fallo en Q2 (intento "+attempts+"): " + e.getMessage() + " -> reiniciando desde 1.");
                // vuelve a logearse en la siguiente iteración
            }
        }
    }
}