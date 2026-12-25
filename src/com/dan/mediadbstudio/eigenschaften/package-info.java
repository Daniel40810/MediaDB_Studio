/**
 * Eigenschaften der Fassungen (Stufe E3): was ORDX über eine Datei herausfindet – Format, Maße, Dauer, Ton.
 *
 * <p>Die Datenbank liest eingelagerte und verwiesene Fassungen selbst (Paket {@code MDB_EIGENSCHAFTEN}); das
 * Studio liest mit derselben Engine ({@code lib/ORDX_Engine.jar}), was die Datenbank nicht lesen kann: Adressen
 * und alles, wenn es ORDX dort nicht gibt. {@link com.dan.mediadbstudio.eigenschaften.Eigenschaften} macht die
 * Antwort lesbar, {@link com.dan.mediadbstudio.eigenschaften.EigenschaftenDienst} liest und legt ab.</p>
 */
package com.dan.mediadbstudio.eigenschaften;
