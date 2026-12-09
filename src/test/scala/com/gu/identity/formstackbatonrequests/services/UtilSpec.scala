package com.gu.identity.formstackbatonrequests.services

import com.gu.identity.formstackbatonrequests.services.Util.{extractEmails, normalizeEmail}
import org.scalatest.{FreeSpec, Matchers}

class UtilSpec extends FreeSpec with Matchers {
  "Util.extractEmails" - {
    "does not truncate an address whose domain continues after a short TLD-like label" in {
      extractEmails("alice@foo.com.technology") shouldBe List("alice@foo.com.technology")
    }

    "allows a trailing sentence period" in {
      extractEmails("mail a@b.com.") shouldBe List("a@b.com")
    }

    "extracts addresses with long TLDs in full" in {
      extractEmails("x@y.photography") shouldBe List("x@y.photography")
    }

    "extracts multiple addresses and lowercases them" in {
      extractEmails("A@Example.COM, b@example.org") shouldBe List("a@example.com", "b@example.org")
    }

    "ignores text without a valid address" in {
      extractEmails("email@test2com") shouldBe List.empty
    }
  }

  "Util.normalizeEmail" - {
    "trims and lowercases" in {
      normalizeEmail("  Alice@Foo.COM ") shouldBe "alice@foo.com"
    }
  }
}
