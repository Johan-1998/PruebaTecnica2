package com.evalart.automation.pages;

import com.evalart.automation.core.BasePage;
import org.openqa.selenium.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class SuccessPage extends BasePage {

    // Caja negra del hash (en tu screenshot aparece con "break-all")
    private final By hashBox = By.cssSelector("p.break-all, .break-all, [class*='break-all']");

    public SuccessPage(WebDriver driver) { super(driver); }

    /** Heurística para saber si estamos en la página de éxito */
    public boolean isOnSuccess() {
        try {
            if (!driver.findElements(hashBox).isEmpty()) {
                for (WebElement e : driver.findElements(hashBox)) {
                    if (e.isDisplayed()) return true;
                }
            }
            String body = driver.findElement(By.tagName("body")).getText();
            Thread.sleep(30000);
            return body != null && body.toLowerCase().contains("felicidades, has terminado la prueba exitosamente");
        } catch (Exception e) {
            return false;
        }
    }

    /** Devuelve el hash en una sola línea, sin espacios ni saltos */
    public String getHash() {
        // 1) Intentar leer directamente la caja del hash
        try {
            for (WebElement el : driver.findElements(hashBox)) {
                if (!el.isDisplayed()) continue;
                String compact = el.getText().replaceAll("\\s+", "");
                if (!compact.isBlank()) return compact;
            }
        } catch (Exception ignore) {}

        // 2) Fallback: buscar en todo el body
        String body = driver.findElement(By.tagName("body")).getText().replaceAll("\\s+", "");

        // Preferimos el formato con prefijo "<General>"
        Matcher m = Pattern.compile("(<General>[0-9A-Za-z=]{20,})").matcher(body);
        if (m.find()) return m.group(1);

        // Último recurso: cualquier token largo tipo hash
        m = Pattern.compile("\\b[0-9A-Za-z=]{20,}\\b").matcher(body);
        if (m.find()) return m.group();

        throw new NoSuchElementException("No se encontró el hash en la página de éxito.");
    }
}