package ilenreste.unpeu.recettesback.repositories;

/**
 * An id and the name to show for it, without the row that holds them. At the root of the repositories because it
 * belongs to no domain: a username and a recipe's title are both read this way.
 */
public interface NamedId {
    String getId();

    String getName();
}
