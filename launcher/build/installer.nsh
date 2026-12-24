; The launcher had another name up to 1.0.0-beta.2. "guid" in package.json is still the one from then, so that Windows
; sees an update and not a second app. An update moves out of the folder with the old name.
!macro customInit
  Push $0
  StrCpy $0 $INSTDIR "" -18
  ${if} $0 == "\minecord-launcher"
    StrCpy $INSTDIR $INSTDIR -18
    StrCpy $INSTDIR "$INSTDIR\cubora-launcher"
  ${endif}
  Pop $0
!macroend

!macro customInstall
  ; A copy of the old installer that nothing uses any more.
  RMDir /r "$LOCALAPPDATA\minecord-launcher-updater"
!macroend
