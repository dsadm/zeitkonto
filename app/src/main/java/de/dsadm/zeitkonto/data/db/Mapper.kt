package de.dsadm.zeitkonto.data.db

import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Jahreskonfig
import de.dsadm.zeitkonto.domain.model.PausenRegel
import de.dsadm.zeitkonto.domain.model.PausenStufe
import de.dsadm.zeitkonto.domain.model.RegionaleFeiertage
import de.dsadm.zeitkonto.domain.model.Tagesinfo
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.MonthDay
import java.time.ZoneId

private fun Long.minuten(): Duration = Duration.ofMinutes(this)

fun ZeitbuchungEntity.toDomain() = Zeitbuchung(id, beginn, ende, ZoneId.of(zeitzone), typ, notiz)

fun Zeitbuchung.toEntity(createdAt: Instant, updatedAt: Instant) = ZeitbuchungEntity(
    id = id, beginn = beginn, ende = ende, zeitzone = zeitzone.id, typ = typ, notiz = notiz,
    createdAt = createdAt, updatedAt = updatedAt,
)

fun AbwesenheitEntity.toDomain() = Abwesenheit(id, datum, typ, umfang, stundenMinuten?.minuten(), notiz, blockId)

fun Abwesenheit.toEntity(createdAt: Instant, updatedAt: Instant) = AbwesenheitEntity(
    id = id, datum = datum, typ = typ, umfang = umfang, stundenMinuten = stunden?.toMinutes(),
    notiz = notiz, blockId = blockId, createdAt = createdAt, updatedAt = updatedAt,
)

fun TagesinfoEntity.toDomain() = Tagesinfo(id, datum, homeoffice)

fun ArbeitszeitmodellEntity.toDomain() = Arbeitszeitmodell(
    id = id,
    gueltigAb = gueltigAb,
    stundenJeWochentag = mapOf(
        DayOfWeek.MONDAY to moMinuten.minuten(),
        DayOfWeek.TUESDAY to diMinuten.minuten(),
        DayOfWeek.WEDNESDAY to miMinuten.minuten(),
        DayOfWeek.THURSDAY to doMinuten.minuten(),
        DayOfWeek.FRIDAY to frMinuten.minuten(),
        DayOfWeek.SATURDAY to saMinuten.minuten(),
        DayOfWeek.SUNDAY to soMinuten.minuten(),
    ),
)

fun Arbeitszeitmodell.toEntity(createdAt: Instant, updatedAt: Instant) = ArbeitszeitmodellEntity(
    id = id,
    gueltigAb = gueltigAb,
    moMinuten = stunden(DayOfWeek.MONDAY).toMinutes(),
    diMinuten = stunden(DayOfWeek.TUESDAY).toMinutes(),
    miMinuten = stunden(DayOfWeek.WEDNESDAY).toMinutes(),
    doMinuten = stunden(DayOfWeek.THURSDAY).toMinutes(),
    frMinuten = stunden(DayOfWeek.FRIDAY).toMinutes(),
    saMinuten = stunden(DayOfWeek.SATURDAY).toMinutes(),
    soMinuten = stunden(DayOfWeek.SUNDAY).toMinutes(),
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun JahreskonfigEntity.toDomain() = Jahreskonfig(jahr, urlaubsanspruch, uebertragVorjahr, bereitsGenommen)

fun EinstellungenEntity.toDomain() = Einstellungen(
    bundesland = bundesland,
    regionaleFeiertage = RegionaleFeiertage(mariaeHimmelfahrtBayern, augsburgerFriedensfest, fronleichnamSachsenThueringen),
    sondertagregel = sondertagregel,
    pausenRegel = PausenRegel(
        aktiv = pausenautomatik,
        stufen = listOf(
            PausenStufe(pause1AbMinuten.minuten(), pause1Minuten.minuten()),
            PausenStufe(pause2AbMinuten.minuten(), pause2Minuten.minuten()),
        ),
    ),
    maxTagesarbeitszeit = maxTagesarbeitszeitMinuten.minuten(),
    saldoObergrenze = saldoObergrenzeMinuten?.minuten(),
    startsaldo = startsaldoMinuten.minuten(),
    stichtag = stichtag,
    urlaubsanspruchJahr = urlaubsanspruchJahr,
    eintrittsdatum = eintrittsdatum,
    verfallResturlaub = MonthDay.of(verfallMonat, verfallTag),
    verfallHinweisVorlaufTage = verfallHinweisVorlaufTage,
)

fun Einstellungen.toEntity(createdAt: Instant, updatedAt: Instant): EinstellungenEntity {
    val stufen = pausenRegel.stufen.sortedBy { it.abMehrAls }
    val s1 = stufen.getOrElse(0) { PausenRegel.ARBZG[0] }
    val s2 = stufen.getOrElse(1) { PausenRegel.ARBZG[1] }
    return EinstellungenEntity(
        bundesland = bundesland,
        mariaeHimmelfahrtBayern = regionaleFeiertage.mariaeHimmelfahrtBayern,
        augsburgerFriedensfest = regionaleFeiertage.augsburgerFriedensfest,
        fronleichnamSachsenThueringen = regionaleFeiertage.fronleichnamSachsenThueringen,
        sondertagregel = sondertagregel,
        pausenautomatik = pausenRegel.aktiv,
        pause1AbMinuten = s1.abMehrAls.toMinutes(),
        pause1Minuten = s1.mindestpause.toMinutes(),
        pause2AbMinuten = s2.abMehrAls.toMinutes(),
        pause2Minuten = s2.mindestpause.toMinutes(),
        maxTagesarbeitszeitMinuten = maxTagesarbeitszeit.toMinutes(),
        saldoObergrenzeMinuten = saldoObergrenze?.toMinutes(),
        startsaldoMinuten = startsaldo.toMinutes(),
        stichtag = stichtag,
        urlaubsanspruchJahr = urlaubsanspruchJahr,
        eintrittsdatum = eintrittsdatum,
        verfallMonat = verfallResturlaub.monthValue,
        verfallTag = verfallResturlaub.dayOfMonth,
        verfallHinweisVorlaufTage = verfallHinweisVorlaufTage,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )
}
