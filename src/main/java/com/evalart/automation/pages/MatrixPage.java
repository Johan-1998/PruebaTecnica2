package com.evalart.automation.pages;

import com.evalart.automation.core.BasePage;
import org.openqa.selenium.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Pregunta 2: matriz + coordenadas -> SOLO usa (sum(x)+1, sum(y)+1) como destino */
public class MatrixPage extends BasePage {

    private final By container = By.cssSelector("form, main, body");
    private final By gridRootCandidates = By.cssSelector("div.grid, [class*='grid-cols-']");
    private final By gridButtons = By.cssSelector("button[name='button_option'], button, input[type='button']");

    // Modal (heurísticas comunes)
    private final By modalCandidates = By.cssSelector(
            ".swal2-popup, [role='dialog'], .modal, .ReactModal__Content, .dialog, .fixed.inset-0, .z-50");
    private final By modalInput = By.cssSelector("input[type='number'], input[type='text'], textarea");

    public MatrixPage(WebDriver driver) { super(driver); }

    public boolean isLoaded() {
        try { waitVisible(container); return true; }
        catch (TimeoutException e) { return false; }
    }

    /** Un ciclo: calcula destino = sum(coords)+(1,1), clic, lee modal, responde. */
    public void solveOneCycle() {
        WebElement scope = waitVisible(container);
        String bodyText = driver.findElement(By.tagName("body")).getText();

        // 1) Construir grilla por DOM (lee grid-cols-XX; si no, asume 14)
        Grid grid = buildGridByDom(scope);

        // 2) Parsear coordenadas y calcular SOLO el destino pedido
        List<Point> coords = parseCoordinates(bodyText);
        if (coords.isEmpty()) throw new RuntimeException("No se detectaron coordenadas (X,Y).");

        Point sum = sumAll(coords);                 // (Σx, Σy)
        Point target1based = sum.translate(1, 1);   // *** OFFSET (1,1) ***

        Optional<Cell> opt = grid.cellAt(target1based.y, target1based.x); // y=fila, x=col
        if (opt.isEmpty())
            throw new RuntimeException("Destino fuera de rango: " + target1based + " (grid="
                    + grid.rowCount() + "x" + grid.colCount() + ")");

        Cell target = opt.get();
        clickCell(target);
        if (!waitModal(1500)) {
            throw new RuntimeException("No apareció el modal tras hacer click en " + target1based);
        }

        // 3) Leer consigna del modal y calcular respuesta
        String question = getVisibleModalText().toLowerCase();
        Integer answer = computeAnswerForModal(question, grid, target);

        // 4) Enviar respuesta; si no cierra, intenta fallbacks de vecinos
        if (answer != null && answerModalAndClose(String.valueOf(answer))) {
            waitGridStable(); // aseguramos que seguimos en la grilla (siguiente ciclo)
            return;
        }
        if (answerModalAndClose(String.valueOf(grid.sumNeighbors8(target.row, target.col)))) {
            waitGridStable();
            return;
        }
        if (answerModalAndClose(String.valueOf(grid.sumNeighbors4(target.row, target.col)))) {
            waitGridStable();
            return;
        }

        throw new RuntimeException("El modal no se cerró con ninguna respuesta calculada.");
    }

    /** Pequeña espera entre ciclos/redibujos (puedes dejarla si tu test la usa). */
    public void waitNextCycleOrSuccess(int ignored) {
        try { Thread.sleep(300); } catch (InterruptedException ignoredEx) {}
    }

    // -------------------- Modal helpers --------------------

    /** Devuelve el MODAL visible con mayor z-index (el superior). */
    private WebElement getTopMostVisibleModal() {
        List<WebElement> visibles = new ArrayList<>();
        for (WebElement m : driver.findElements(modalCandidates)) {
            try { if (m.isDisplayed()) visibles.add(m); } catch (Exception ignore) {}
        }
        if (visibles.isEmpty()) return null;
        JavascriptExecutor js = (JavascriptExecutor) driver;
        visibles.sort((a,b) -> {
            long za = 0, zb = 0;
            try { za = ((Number) js.executeScript(
                    "return parseInt(window.getComputedStyle(arguments[0]).zIndex)||0;", a)).longValue(); } catch (Exception ignore) {}
            try { zb = ((Number) js.executeScript(
                    "return parseInt(window.getComputedStyle(arguments[0]).zIndex)||0;", b)).longValue(); } catch (Exception ignore) {}
            return Long.compare(zb, za);
        });
        return visibles.get(0);
    }

    /** Texto visible del modal actual (normalizado). */
    private String getVisibleModalText() {
        WebElement modal = getTopMostVisibleModal();
        if (modal == null) return "";
        String txt = modal.getText();
        return txt == null ? "" : txt.replaceAll("\\s+", " ").trim();
    }

    /** Interpreta la consigna del modal y calcula la respuesta. */
    private Integer computeAnswerForModal(String q, Grid grid, Cell target) {
        if (q == null) q = "";
        q = q.toLowerCase();

        if (q.contains("columna")) return grid.sumColumn(target.col);
        if (q.contains("fila")) return grid.sumRow(target.row);

        if (q.contains("vecin") || q.contains("alrededor") || q.contains("próxim") || q.contains("proxim")) {

            boolean includeSelf =
                    q.contains("incluyendo") || q.contains("incluye") || q.contains("incluya");

            boolean is4 =
                    q.contains("cardinal") || q.contains("horizontal") || q.contains("vertical") || q.contains("4");

            int sum = is4 ? grid.sumNeighbors4(target.row, target.col)
                    : grid.sumNeighbors8(target.row, target.col);

            if (includeSelf && target.value != null) sum += target.value;

            return sum;
        }

        return null;
    }

    private boolean waitModal(long timeoutMs) {
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            if (getTopMostVisibleModal() != null) return true;
            try { Thread.sleep(80); } catch (InterruptedException ignored) {}
        }
        return false;
    }

    /** IMPORTANTE: SOLO pulsa botones dentro del modal superior; sin fallback global. */
    private boolean answerModalAndClose(String value) {
        try {
            WebElement modal = getTopMostVisibleModal();
            if (modal == null) return false;

            // input dentro del modal
            WebElement input = null;
            for (WebElement i : modal.findElements(modalInput)) {
                if (i.isDisplayed() && i.isEnabled()) { input = i; break; }
            }
            if (input == null) return false;

            input.click();
            input.sendKeys(Keys.chord(Keys.CONTROL, "a"));
            input.sendKeys(Keys.DELETE);
            input.sendKeys(value);

            // botón "Enviar"/"Aceptar"/"OK" SOLO dentro del modal
            WebElement ok = null;
            List<By> okLocators = Arrays.asList(
                    By.cssSelector(".swal2-confirm, [data-testid='confirm'], [data-confirm]"),
                    By.xpath(".//button[normalize-space()='OK' or normalize-space()='Ok' or normalize-space()='Aceptar' or normalize-space()='Enviar']"),
                    By.xpath(".//button[contains(translate(.,'ACEPTARENVIAROK','aceptarenviarok'),'aceptar') or " +
                            "contains(translate(.,'ACEPTARENVIAROK','aceptarenviarok'),'enviar') or " +
                            "normalize-space(.)='OK' or normalize-space(.)='Ok']")
            );
            for (By loc : okLocators) {
                List<WebElement> btns = modal.findElements(loc);
                for (WebElement b : btns) {
                    if (b.isDisplayed() && b.isEnabled()) { ok = b; break; }
                }
                if (ok != null) break;
            }
            if (ok == null) return false;

            try { ok.click(); } catch (Exception e) { jsClick(ok); }

            // esperar cierre del MISMO modal
            long end = System.currentTimeMillis() + 4000;
            while (System.currentTimeMillis() < end) {
                if (getTopMostVisibleModal() == null) return true; // cerrado
                try { Thread.sleep(80); } catch (InterruptedException ignored) {}
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /** Confirma que seguimos en la grilla y no nos fuimos a login. */
    private void waitGridStable() {
        long end = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < end) {
            if (isOnLogin()) throw new RuntimeException("Navegó a login tras cerrar modal (posible click fuera del modal).");
            int count = driver.findElements(gridButtons).size();
            if (count > 0 && getTopMostVisibleModal() == null) return;
            try { Thread.sleep(120); } catch (InterruptedException ignored) {}
        }
    }

    private boolean isOnLogin() {
        try {
            if (!driver.findElements(By.cssSelector("input[type='password']")).isEmpty()) return true;
            String body = driver.findElement(By.tagName("body")).getText().toLowerCase();
            return body.contains("iniciar sesión") || body.contains("login");
        } catch (Exception e) { return false; }
    }

    // -------------------- Grid por DOM --------------------

    private Grid buildGridByDom(WebElement scope) {
        WebElement root = null;
        List<WebElement> roots = scope.findElements(gridRootCandidates);
        for (WebElement r : roots) {
            String cls = (r.getAttribute("class") + "").toLowerCase();
            if (cls.contains("grid")) { root = r; break; }
        }
        if (root == null) root = scope;

        int cols = parseTailwindCols(root.getAttribute("class"));
        if (cols <= 0) cols = parseTailwindCols(scope.getAttribute("class"));
        if (cols <= 0) cols = 14; // fallback por defecto

        List<WebElement> buttons = root.findElements(gridButtons).stream()
                .filter(WebElement::isDisplayed)
                .filter(WebElement::isEnabled)
                .collect(Collectors.toList());
        if (buttons.size() < 4) {
            buttons = scope.findElements(gridButtons).stream()
                    .filter(WebElement::isDisplayed)
                    .filter(WebElement::isEnabled)
                    .collect(Collectors.toList());
        }
        if (buttons.isEmpty()) throw new RuntimeException("No se encontraron botones de la matriz.");

        List<List<Cell>> matrix = new ArrayList<>();
        int r = 0, c = 0;
        List<Cell> current = new ArrayList<>();
        for (WebElement b : buttons) {
            Integer val = tryParseInt(b.getText());
            current.add(new Cell(r, c, b, val));
            c++;
            if (c == cols) {
                matrix.add(current);
                current = new ArrayList<>();
                r++; c = 0;
            }
        }
        if (!current.isEmpty()) matrix.add(current);
        return new Grid(matrix);
    }

    private int parseTailwindCols(String classAttr) {
        if (classAttr == null) return -1;
        Matcher m = Pattern.compile("grid-cols-(\\d+)").matcher(classAttr);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    private Integer tryParseInt(String s) {
        try {
            String t = s == null ? "" : s.replaceAll("[^\\d-]+", "");
            if (t.isBlank()) return null;
            return Integer.parseInt(t);
        } catch (Exception e) { return null; }
    }

    private void clickCell(Cell cell) {
        try { cell.el.click(); } catch (Exception e) { jsClick(cell.el); }
    }

    // -------------------- Coordenadas --------------------

    /** Extrae todas las (x,y) del texto del enunciado. */
    private List<Point> parseCoordinates(String pageText) {
        Matcher m = Pattern.compile("\\((\\-?\\d+)\\s*,\\s*(\\-?\\d+)\\)").matcher(pageText);
        List<Point> out = new ArrayList<>();
        while (m.find()) out.add(new Point(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))));
        return out;
    }

    /** Suma vectorial de todas las coordenadas (traducción desde el origen). */
    private Point sumAll(List<Point> pts) {
        int x = 0, y = 0;
        for (Point p : pts) { x += p.x; y += p.y; }
        return new Point(x, y);
    }

    // -------------------- tipos internos --------------------

    private static class Grid {
        final List<List<Cell>> m; // m.get(row).get(col)  [row/col 0-index internamente]
        Grid(List<List<Cell>> m) { this.m = m; }

        Optional<Cell> cellAt(int row1based, int col1based) {
            int r = row1based - 1;
            int c = col1based - 1;
            if (r < 0 || c < 0) return Optional.empty();
            if (r >= m.size()) return Optional.empty();
            if (c >= m.get(r).size()) return Optional.empty();
            return Optional.of(m.get(r).get(c));
        }

        int rowCount() { return m.size(); }
        int colCount() { return m.isEmpty() ? 0 : m.get(0).size(); }

        int sumRow(int r0) {
            int sum = 0;
            if (r0 < 0 || r0 >= m.size()) return 0;
            for (Cell k : m.get(r0)) if (k.value != null) sum += k.value;
            return sum;
        }

        int sumColumn(int c0) {
            int sum = 0;
            for (List<Cell> row : m) {
                if (c0 >= 0 && c0 < row.size()) {
                    Integer v = row.get(c0).value;
                    if (v != null) sum += v;
                }
            }
            return sum;
        }

        int sumNeighbors8(int r, int c) {
            int sum = 0;
            for (int dr = -1; dr <= 1; dr++) for (int dc = -1; dc <= 1; dc++) {
                if (dr == 0 && dc == 0) continue;
                Cell k = get(r + dr, c + dc);
                if (k != null && k.value != null) sum += k.value;
            }
            return sum;
        }

        int sumNeighbors4(int r, int c) {
            int[][] d = {{-1,0},{1,0},{0,-1},{0,1}};
            int sum = 0;
            for (int[] v : d) {
                Cell k = get(r + v[0], c + v[1]);
                if (k != null && k.value != null) sum += k.value;
            }
            return sum;
        }

        private Cell get(int r, int c) {
            if (r < 0 || r >= m.size()) return null;
            if (c < 0 || c >= m.get(r).size()) return null;
            return m.get(r).get(c);
        }
    }

    private static class Cell {
        final int row, col; // 0-index
        final WebElement el;
        final Integer value;
        Cell(int row, int col, WebElement el, Integer value) { this.row=row; this.col=col; this.el=el; this.value=value; }
    }

    private static class Point {
        final int x, y; // x=columna, y=fila (1-index cuando vienen del enunciado)
        Point(int x, int y) { this.x = x; this.y = y; }
        Point translate(int dx, int dy) { return new Point(x + dx, y + dy); }
        @Override public boolean equals(Object o){ if(this==o)return true; if(!(o instanceof Point))return false; Point p=(Point)o; return x==p.x && y==p.y; }
        @Override public int hashCode(){ return Objects.hash(x,y); }
        @Override public String toString(){ return "("+x+","+y+")"; }
    }
}