package com.gu.identity.formstackbatonrequests.services

object Util {
  // Only accepts whole addresses: the lookbehind/lookahead stop a match from starting or ending in the middle of a longer
  // address (e.g. "alice@foo.com.technology" must not match as "alice@foo.com"). A trailing sentence period is still allowed.
  private val emailReg =
    """(?i)(?<![A-Z0-9._%+-])[A-Z0-9._%+-]+@(?:[A-Z0-9](?:[A-Z0-9-]*[A-Z0-9])?\.)+[A-Z]{2,63}(?![A-Z0-9-]|\.[A-Z0-9])""".r

  def normalizeEmail(email: String): String = email.trim.toLowerCase

  def extractEmails(txt: String): List[String] = emailReg.findAllIn(txt).map(normalizeEmail).toList
}
