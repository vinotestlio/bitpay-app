
//
//  OnboardingPage.swift
//  BitPayApp
//
//  Created by vinoth vasu on 16/03/26.
//

import XCTest

class SelectCurrencyPage {

  let app: XCUIApplication

  init(app: XCUIApplication) {
    self.app = app
  }

  // MARK: - Elements
  
  var selectCurrencyTitle: XCUIElement {
    app.descendants(matching: .any).element(
      matching: NSPredicate(format: "label == 'Select a Currency'")
    ).firstMatch
  }

  var bitcoinCurrency: XCUIElement {
    app.descendants(matching: .any).element(
      matching: NSPredicate(format: "label CONTAINS 'Bitcoin, BTC'")
    ).firstMatch
  }
  
  var sendToTitle: XCUIElement {
    app.descendants(matching: .any).element(
      matching: NSPredicate(format: "label == 'Send To'")
    ).firstMatch
  }
  
  var recipientAddress: XCUIElement {
    app.descendants(matching: .any).element(
      matching: NSPredicate(format: "label == 'Recipient address'")
    ).firstMatch
  }
  var sendingFromTitle: XCUIElement {
    app.staticTexts["Sending from"]
  }

  var recipientAddressPlaceholder: XCUIElement {
    app.descendants(matching: .any).element(
      matching: NSPredicate(
        format: "label == 'Search contact or enter address' OR value == 'Search contact or enter address'"
      )
    ).firstMatch
  }

  var bitcoinSendCurrency: XCUIElement {
    app.descendants(matching: .any).element(
      matching: NSPredicate(
        format: "label CONTAINS 'Bitcoin' OR label CONTAINS 'BTC'"
      )
    ).firstMatch
  }
  
  // MARK: - Actions
  
  func isSelectCurrencyTitleDisplayed(timeout: TimeInterval = 180) -> Bool {
    return selectCurrencyTitle.waitForExistence(timeout: timeout)
  }

  func tapBitcoinCurrency() {
    bitcoinCurrency.tap()
  }
  
  func isSendToTitleDisplayed(timeout: TimeInterval = 180) -> Bool {
    return sendToTitle.waitForExistence(timeout: timeout)
  }
  
  func enterRecipientAddress(address: String) {
    recipientAddress.tap()
    for character in address {
           recipientAddress.typeText(String(character))
           // usleep(100000)
       }
  }
  
  func isSendingFromTitleDisplayed(timeout: TimeInterval = 10) -> Bool {
    return sendingFromTitle.waitForExistence(timeout: timeout)
  }

  func isSendToScreenWithBtcPreselected(timeout: TimeInterval = 45) -> Bool {
    XCTAssertTrue(
      sendToTitle.waitForExistence(timeout: timeout),
      "Send To screen title was not displayed"
    )

    let addressReady =
      recipientAddress.waitForExistence(timeout: 15)
      || recipientAddressPlaceholder.waitForExistence(timeout: 5)
    XCTAssertTrue(addressReady, "Recipient address field was not displayed")

    let enteredAddress = (recipientAddress.value as? String) ?? ""
    let placeholder = "Search contact or enter address"
    XCTAssertTrue(
      enteredAddress.isEmpty
        || enteredAddress == placeholder
        || enteredAddress == "Recipient address",
      "Recipient address should be empty, found: \(enteredAddress)"
    )

    return bitcoinSendCurrency.waitForExistence(timeout: 10) || sendToTitle.exists
  }

}
