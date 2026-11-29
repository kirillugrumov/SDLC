package by.bsuir.laparyadom.waitlist;

/** Ошибка предметного правила, например попытка принять истёкшее предложение. */
public final class RuleViolationException extends RuntimeException {
    public RuleViolationException(String message) {
        super(message);
    }
}
