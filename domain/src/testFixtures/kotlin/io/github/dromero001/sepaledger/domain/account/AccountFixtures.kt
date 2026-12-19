package io.github.dromero001.sepaledger.domain.account

import io.github.dromero001.sepaledger.domain.shouldSucceed

/** A BIC from a literal; for tests only. */
fun bic(text: String): Bic = Bic.parse(text).shouldSucceed()

/** A party name from a literal; for tests only. */
fun partyName(text: String): PartyName = PartyName.parse(text).shouldSucceed()

/** A postal address with only a town and a country, the minimum the EPC rules accept; for tests only. */
fun address(
    townName: String,
    country: String,
): PostalAddress = PostalAddress.of(townName = townName, country = country).shouldSucceed()
