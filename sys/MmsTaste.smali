.class public final Lde/schlenstedt/MmsTaste;
.super Ljava/lang/Object;
.source "MmsTaste.java"

# Ergaenzung fuer Punkts SMS-Eingabe: Pfeil hoch/runter bewegt den Cursor zeilenweise wie in jedem Texteditor
# (Spalte bleibt erhalten, Gedrueckthalten wiederholt gleichmaessig). In der ersten Zeile springt hoch an den
# Textanfang, in der letzten springt runter ans Textende. Vorher: Punkt bewegte nur ein Zeichen pro Druck.

.method public static taste(Landroid/view/View;ILandroid/view/KeyEvent;)Z
    .locals 6

    invoke-virtual {p2}, Landroid/view/KeyEvent;->getAction()I
    move-result v0
    if-nez v0, :nein

    const/16 v0, 0x13
    if-eq p1, v0, :los
    const/16 v0, 0x14
    if-ne p1, v0, :nein

    :los
    instance-of v0, p0, Landroid/widget/EditText;
    if-eqz v0, :nein
    check-cast p0, Landroid/widget/EditText;
    invoke-virtual {p0}, Landroid/widget/EditText;->getLayout()Landroid/text/Layout;
    move-result-object v1
    if-eqz v1, :nein

    invoke-virtual {p0}, Landroid/widget/EditText;->getSelectionStart()I
    move-result v2
    if-gez v2, :ok
    const/4 v2, 0x0
    :ok
    invoke-virtual {v1, v2}, Landroid/text/Layout;->getLineForOffset(I)I
    move-result v3

    const/16 v0, 0x13
    if-ne p1, v0, :runter
    add-int/lit8 v3, v3, -0x1
    if-gez v3, :zeile
    const/4 v4, 0x0
    goto :setzen

    :runter
    add-int/lit8 v3, v3, 0x1
    invoke-virtual {v1}, Landroid/text/Layout;->getLineCount()I
    move-result v4
    if-lt v3, v4, :zeile
    invoke-virtual {p0}, Landroid/widget/EditText;->length()I
    move-result v4
    goto :setzen

    :zeile
    invoke-virtual {v1, v2}, Landroid/text/Layout;->getPrimaryHorizontal(I)F
    move-result v5
    invoke-virtual {v1, v3, v5}, Landroid/text/Layout;->getOffsetForHorizontal(IF)I
    move-result v4

    :setzen
    invoke-virtual {p0, v4}, Landroid/widget/EditText;->setSelection(I)V
    const/4 v0, 0x1
    return v0

    :nein
    const/4 v0, 0x0
    return v0
.end method
