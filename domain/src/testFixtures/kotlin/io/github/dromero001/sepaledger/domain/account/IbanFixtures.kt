package io.github.dromero001.sepaledger.domain.account

import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.property.Arb
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import java.math.BigInteger

/** An IBAN from a literal; for tests only. */
fun iban(text: String): Iban = Iban.parse(text).shouldSucceed()

/** Valid German IBANs with random account numbers: the check digits are computed with ISO 7064 MOD 97-10. */
fun Arb.Companion.iban(): Arb<Iban> =
    Arb.list(Arb.element(('0'..'9').toList()), 18..18).map { digits ->
        val bban = digits.joinToString("")
        iban("DE" + checkDigits("DE", bban) + bban)
    }

private fun checkDigits(
    countryCode: String,
    bban: String,
): String {
    val numeric = (bban + countryCode + "00").map { Character.getNumericValue(it) }.joinToString("")
    val checkDigits = 98 - BigInteger(numeric).mod(BigInteger.valueOf(97)).toInt()
    return checkDigits.toString().padStart(2, '0')
}
