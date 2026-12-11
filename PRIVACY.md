# FitFuel Privacy Policy

_Last updated: December 11, 2026_

FitFuel is a student project (SJSU CMPE 195, Group 20): an Android meal-planning and nutrition-tracking app with a small companion backend. This policy explains what data FitFuel uses, including data from WHOOP when you choose to connect it.

## Data you enter

Weight, height, age, sex, fitness goal, calories and protein eaten, and your meal feedback are stored **on your phone only** (in the app's local database). When you ask for meal recommendations, the app sends your remaining calories and protein, your goal, your meal-tag preferences and the meal catalog to the FitFuel backend. The backend uses them for that one request and does not store them.

## WHOOP data (optional)

If you tap **Connect WHOOP** and approve access on WHOOP's own sign-in page, FitFuel requests these WHOOP permissions only:

- `read:cycles`: daily energy expenditure (kilojoules), strain and average heart rate
- `read:recovery`: recovery score and resting heart rate
- `read:body_measurement`: height and weight
- `offline`: lets the backend refresh access without asking you to sign in every hour

FitFuel uses this data only to fill in calories burned, weight and height for the day you sync, and to show strain and recovery next to them. Synced values are saved on your phone only when you tap **Save Day**.

The WHOOP access and refresh tokens are kept on the FitFuel backend, in a local file readable only by the server's owner. They never reach the phone. FitFuel identifies your install with a random ID, not your name or email, and does not request WHOOP's `read:profile` scope.

## What FitFuel does not do

- It does not sell, rent or share your data with anyone.
- It does not use your data for advertising or analytics.
- It does not send WHOOP data to OpenAI or any other third party. The optional OpenAI step receives only meal options and remaining calories/protein.

## Disconnecting and deleting data

- **Disconnect** on the WHOOP card revokes FitFuel's access at WHOOP and deletes your tokens from the backend.
- You can also remove FitFuel's access from your WHOOP account settings at any time.
- Uninstalling the app or clearing its storage deletes everything stored on your phone.

## Contact

Questions: open an issue on this project's GitHub repository, or contact the team listed in the [README](README.md).
