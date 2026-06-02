package com.expensetracker.parser

/**
 * Result type returned by [TransactionParser.parse].
 *
 * [Success] carries a fully-populated [TransactionCandidate] ready to be
 * handed to the rule engine and then inserted into Room.
 *
 * [Rejected] carries a human-readable reason that is debug-logged and
 * then silently discarded — callers must not surface it to the user.
 */
sealed class ParseResult {
    data class Success(val candidate: TransactionCandidate) : ParseResult()
    data class Rejected(val reason: String) : ParseResult()
}
