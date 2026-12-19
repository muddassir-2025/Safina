# Safina App — Complete UI, UX, Feature and Backend Redesign

I want to redesign and significantly expand the existing Safina application. This is not a request to build a new application from scratch. First, inspect the existing project, understand its architecture, identify the current screens, features, data models, and backend APIs, and then implement the redesign while preserving existing functionality wherever specified.

The app is primarily a peaceful Islamic reading and remembrance application. It should feel beautiful, minimal, distraction-free, premium, and comfortable to use for long reading sessions.

**Important:** You cannot see the reference screenshots, so I have described their relevant layouts and components in detail below. Follow these written descriptions rather than assuming that you have access to the images.

---

# 1. Overall App Structure

The application will have four primary navigation tabs:

1. Home
2. Read
3. Dhikr
4. Media

Use a persistent bottom navigation bar across these four main sections.

The navigation bar should be minimal, elegant, and consistent with Safina's existing visual identity. Use the existing application theme, colours, typography, and design language. Do not copy the appearance or exact icons of YouTube or another application.

Use simple, recognizable icons and labels. The bottom bar should have sufficient spacing and should not take unnecessary screen space.

The four tabs should be:

- Home — Main dashboard and recently used content.
- Read — A library for Quran, Hadith, Learn Islam, and future reading collections.
- Dhikr — All existing and future Dhikr cards and Scene Studio functionality.
- Media — A restricted YouTube experience described in detail later.

Remove the existing navigation structure if necessary to support this new organization, but do not remove existing functionality without understanding where it is currently used.

# 2. Home Screen Redesign

The current home screen contains:

- The Safina heading.
- A subtitle saying "peace".
- Several icons beside the heading, including book, search, add, image, and heart.
- A section called "Your Dhikr".
- Multiple Dhikr cards, such as Garden, Winter, and Ocean.

I want this screen simplified.

### Header

At the top, display only:

**Safina**

Remove the subtitle "peace".

On the right side, retain only one circular heart icon. This heart icon will now serve as the global Settings button.

Remove the other header icons, including the book, search, add, and image icons. Their relevant functionality must be relocated to the appropriate sections of the application.

Tapping the heart opens the global Settings screen.

All application-wide settings must be accessible from this one location.

### Main content cards

Below the header, display the following cards vertically:

1. Quran
2. Hadith
3. Learn Islam
4. Recently Used Dhikr

The Quran, Hadith, and Learn Islam cards should have a consistent visual style.

Use large, attractive rectangular cards with beautiful backgrounds, illustrations, or subtle environmental imagery. The current Safina cards use scenery such as gardens, winter landscapes, and oceans. You can preserve this visual direction but improve the presentation.

The cards should look premium, readable, and consistent.

The Quran card should open the existing Quran section.

The Hadith card should open the Hadith section.

The Learn Islam card should open the Learn Islam section.

### Recently Used Dhikr

Do not display multiple Dhikr cards on the home screen as currently happens.

Instead, show only one card representing the most recently used Dhikr.

It should display the relevant Dhikr name and its current state or progress, where applicable.

Tapping it should open that particular Dhikr.

If no Dhikr has been used yet, show an appropriate empty state or a sensible default.

The full collection of Dhikr cards will remain accessible through the Dhikr tab.

# 3. Read Tab — A Reading Library

This is an important part of the redesign.

Think of the Read tab as a desktop or library where all reading collections are organized.

Initially, display three large rectangular collection cards:

- Quran
- Hadith
- Learn Islam

These cards should use the same large-card visual style as the cards on the Home screen.

The administrator must be able to create additional collection cards in the future.

The architecture should support multiple levels:

**Main collection → Categories or subcollections → Reading documents**

For example:

Read
- Quran
- Hadith
    - Hadith Category 1
        - Document 1
        - Document 2
    - Hadith Category 2
        - Document 3
        - Document 4
- Learn Islam
    - Category 1
        - Document 1

The design should make it easy to browse this hierarchy.

## 3.1 Quran

The Quran section already exists.

Do not unnecessarily redesign or break its existing functionality.

When the user taps Quran from the Read tab, open the existing Surah selection screen.

Reuse the existing Surah screen and its functionality.

The current Quran functionality and structure should remain fixed. The administrator should not be able to change the existing Quran Surah collection through the new content-management system.

Preserve existing Quran reading, Arabic and English translation, bookmarks, search, text controls, and other working functionality.

## 3.2 Hadith — Category Screen

The Hadith collection will be dynamically managed by the administrator.

Initially, there will be no predefined categories. The administrator will create categories through Developer Mode.

For example, the administrator might create five categories:

- Forty Hadith
- Sahih al-Bukhari
- Sahih Muslim
- Riyad as-Salihin
- Daily Hadith

These are examples only. Do not hardcode them.

The categories should appear as large rectangular cards, similar to the Quran and other collection cards.

Normal users can tap a category to enter it.

Administrators should have a three-dot overflow menu on each category card for management operations.

The category screen should also include an appropriate search facility.

## 3.3 Hadith — Documents Screen

When the user enters a particular Hadith category, show a screen inspired by the existing Quran Surah browsing screen.

At the top, display three navigation options:

1. Hadith
2. Bookmarks
3. Search

Below these options, display a search input.

Below the search input, display all the Markdown documents uploaded to that category.

Each Markdown document should appear as a small rectangular card, similar to the existing Surah cards.

Each card should display its document title and any useful secondary information.

### Normal user view

Normal users should only see a bookmark star on the right side of each document card.

They must be able to bookmark and unbookmark documents.

They must not see upload, edit, delete, or move controls.

### Administrator view

Administrators should be able to:

- Upload Markdown files.
- Edit documents.
- Delete documents.
- Move documents to another category.
- Manage the order of documents.

Each document card should have a three-dot overflow menu for these operations.

The upload action should be accessible from the Hadith category screen.

Support `.md` files as the content format.

When a file is uploaded, extract its title and Markdown content appropriately and display it as a document card.

Do not simply display a filename as the document's entire content.

## 3.4 Learn Islam

Learn Islam should use the same hierarchical system as Hadith.

It should have:

- Large category cards.
- Small Markdown document cards inside categories.
- Search.
- Bookmarks.
- Markdown document reading.
- Administrator upload, edit, delete, and move operations.

The only difference is the content collection itself.

Do not create an entirely separate implementation for Learn Islam if the same reusable collection and document components can support both Hadith and Learn Islam.

Build these screens as reusable components driven by collection data.

# 4. Markdown Reading Experience

This is one of the most important parts of the application.

When a user opens a Hadith or Learn Islam Markdown document, display it using a beautiful reading interface.

Use the existing Quran reader as a visual reference, but adapt the interface for English-only content.

### Header and toolbar

The reading screen should have a simple toolbar.

It should contain:

- Back arrow.
- Document title.
- Search icon.
- Text settings icon.
- Auto-scroll icon.

Do not include the existing Quran Arabic/English language-selection control or the collapse/expand language interface.

These documents are English-only.

The toolbar should remain clean and should not become crowded.

### Document appearance

Display the Markdown document with proper formatting.

Support:

- Headings.
- Paragraphs.
- Bold and italic text.
- Ordered and unordered lists.
- Blockquotes.
- Links.
- Appropriate spacing between sections.
- Other standard Markdown features.

The reader should have comfortable margins, readable typography, and enough line spacing for extended reading.

Avoid showing raw Markdown syntax to the user.

### Reading features

Preserve or implement the following:

**Bookmark:** Users can bookmark the document.

**Copy:** Users can copy the relevant text or document content.

**Search:** Search within the currently open document and highlight matching results.

**Text settings:** Allow users to adjust text size and other useful reading preferences.

**Auto-scroll:** Allow users to automatically scroll through the document. Provide appropriate controls to start, pause, resume, and stop scrolling, and allow the user to adjust the speed.

The reading experience should be distraction-free.

The same reusable Markdown reader should work for both Hadith and Learn Islam.

# 5. Administrator Content Management System

We need a proper administrator workflow because content will be uploaded and maintained centrally.

Do not implement administrator functionality as simple client-side visibility conditions.

The backend must verify administrator permissions.

## 5.1 Developer Mode

All administrator controls should be hidden from normal users.

An administrator must sign in using an authorized email account.

Inside the global Settings screen, if the authenticated account is authorized, display a setting:

**Developer Mode**

This should be a toggle.

When Developer Mode is enabled, administrator-only controls become visible throughout the application.

When disabled, the interface should return to the normal user experience.

Do not rely on a hardcoded email address or a locally stored Boolean as the actual security mechanism.

Use proper server-side authorization, authenticated sessions, and an administrator allowlist or role-based permission system.

The server must independently verify that the user is an administrator before accepting any content-management operation.

## 5.2 Upload and Edit Markdown Documents

Administrators must be able to upload `.md` files into the appropriate categories.

They should also be able to edit existing Markdown documents.

When the administrator taps Edit:

1. Open a Markdown editor.
2. Load the existing document content.
3. Allow the administrator to edit the Markdown source.
4. Provide an option to preview the rendered document.
5. Allow the administrator to switch between editing and previewing.
6. Provide a Save option.

The preview must resemble the actual user-facing reading screen.

Do not save accidental edits simply because the administrator switches between editor and preview.

## 5.3 Move Documents Between Categories

This feature is particularly important.

Suppose a Hadith category contains seven documents.

The administrator should be able to select multiple documents and move them to another category.

The process should work as follows:

1. Enter a category.
2. Enable selection mode.
3. Select one or more document cards.
4. Choose Move.
5. Select the destination category.
6. Add the move operation to the pending changes.
7. Continue performing other management operations.
8. Press Save when all changes are complete.

The administrator must not be required to save after every individual move.

The same process should work for other supported content-management operations, such as changing document order or moving documents between appropriate collections.

## 5.4 Draft Changes and Publish

This must be a proper batch-management workflow.

Administrators should be able to perform several operations before publishing:

- Create categories.
- Edit categories.
- Delete categories.
- Upload documents.
- Edit documents.
- Delete documents.
- Move documents.
- Change ordering.

All these operations should remain in a pending draft until the administrator presses Save or Publish.

Display a clear indication when unsaved changes exist.

Provide options to save/publish or discard pending changes.

When the administrator publishes:

- Submit the changes to the backend as one logical batch.
- Validate the changes.
- Persist the updated content structure.
- Publish the updated structure atomically so users do not see a partially updated hierarchy.
- Make the published content available to all users.

Normal users should see the latest published content without needing to reinstall or manually update the application.

Implement suitable synchronization, cache invalidation, and refresh behaviour so changes become available promptly.

The administrator should receive clear success or error feedback.

Do not lose pending changes when a network request fails.

# 6. Dhikr Tab

Move all existing Dhikr-related functionality into its own dedicated Dhikr tab.

This includes the existing Scene Studio-related functionality, creation actions, and upload actions that are currently accessible through the top icons.

Do not remove the existing Scene Studio capabilities.

Instead, reorganize them into this new section.

### Dhikr tab layout

At the top, display:

- A search input.
- The existing create/Studio action.
- The existing upload action.

Below these controls, display the user's Dhikr cards.

Users should be able to create multiple Dhikr cards and select any card to open and use it.

Use the existing Dhikr card design and functionality wherever possible.

Keep the screen simple and organized.

Do not duplicate existing Dhikr cards on the Home screen. The Home screen should show only the most recently used one, while this tab contains the complete collection.

Preserve existing progress, counters, backgrounds, and other working Dhikr features.

# 7. Media Tab — Restricted YouTube Experience

This section needs careful technical investigation before implementation.

I want the Media tab to provide a restricted YouTube experience.

The user should be able to access content from channels they already subscribe to, without having access to the distracting parts of YouTube.

The intended experience is based on the YouTube mobile website inside a WebView, but the allowed destinations and interactions must be tightly restricted.

## 7.1 Allowed YouTube interface

The only primary YouTube navigation options should be:

- Subscriptions.
- User/account icon.

Do not expose:

- Home feed.
- Shorts feed.
- Search.
- Explore.
- Trending.
- Other unrelated navigation destinations.

The subscription feed should display content from channels the user follows.

Where supported, this includes:

- Normal videos.
- Channel posts.
- Shorts originating from subscribed channels.

Do not expose content from channels that the user does not subscribe to.

## 7.2 Video playback

When a user taps a video from the subscription feed, open the video player.

The video should play normally.

However, I do not want the usual recommendation feed below the video.

The area below or around the player where recommendations would normally appear should be an empty black or dark background.

Do not display suggested videos, unrelated recommendations, or distracting content.

The user should have a way to return to the subscription feed.

## 7.3 Shorts behaviour

This is an especially important problem.

Suppose a user sees a Short from a subscribed channel in the subscription feed.

When the user opens that Short, it should play.

However, the user must not be able to vertically scroll into an unrestricted Shorts feed containing random or unrelated recommendations.

The desired behaviour is:

- Play the selected Short.
- Do not allow swiping into unrelated Shorts.
- Provide a way to return to the subscription feed.
- Allow the user to manually open another Short from the subscription feed.

Do not expose the general Shorts browsing experience.

## 7.4 Navigation and security restrictions

The user must not be able to bypass these restrictions by navigating to another YouTube section.

Use a strict navigation allowlist.

Restrict unexpected routes, external links, redirects, and other navigation destinations.

Do not provide search, URL entry, or unrestricted browsing inside the Media tab.

Preserve the ability for users to authenticate with their own YouTube account where supported.

## 7.5 Important technical investigation

Before implementing this, investigate the actual capabilities and limitations of YouTube's current mobile website, WebView, supported embedding options, authentication requirements, and applicable YouTube policies.

Do not assume that hiding a button with CSS is sufficient to enforce a restriction.

Do not rely exclusively on brittle CSS selectors, injected scripts, or visual hiding to claim that navigation is blocked.

Do not bypass YouTube authentication protections, advertisements, DRM, or platform restrictions.

Determine whether the required subscription feed, channel posts, videos, and Shorts behaviour can reliably be achieved through the proposed WebView architecture.

If a requested behaviour cannot be reliably enforced because of YouTube's technical or policy limitations, explain the limitation and propose the closest supported implementation before presenting it as complete.

My priority is a distraction-free subscription-only experience, not simply displaying the YouTube website inside a WebView.

# 8. Global Settings and Theme Improvements

All settings should be accessible through the heart icon in the Home header.

Do not leave application-wide settings scattered across different screens.

Preserve existing settings and organize them properly.

## 8.1 Dark Mode

Improve the current dark mode.

Currently, the warmth setting makes the light interface slightly sandy, which is acceptable.

However, when dark mode is enabled, the interface becomes brownish.

I do not want this.

Create a separate dark colour palette with deep neutral black and grey tones.

The dark mode should feel modern, comfortable, and elegant.

Use appropriate contrast for:

- Backgrounds.
- Cards.
- Text.
- Icons.
- Borders.
- Navigation bars.
- Input fields.
- Reading screens.
- Dialogs and menus.

The warmth setting should not turn dark mode into a brown theme.

Keep the warmth behaviour appropriate for light mode, and ensure dark mode remains neutral.

Do not simply invert the light theme.

## 8.2 Quran and Hadith Reminders

The Quran section already has reminder functionality.

Add equivalent reminder functionality for Hadith.

Users should be able to configure Hadith reminders in the appropriate Settings section.

Reuse the existing reminder architecture wherever possible.

Avoid creating a completely separate notification system if the existing one can be extended.

## 8.3 Hadith Widget

The existing Quran widget should also be available for Hadith.

Add a Hadith widget using the same design language and integration approach as the existing Quran widget.

It should display relevant Hadith content and use the application's existing data and reminder architecture where appropriate.

Inspect how the Quran widget currently works before implementing this so the new widget follows the same conventions.

# 9. Backend and Data Architecture

The application already has a backend.

At present, the backend primarily supports Scene Studio functionality.

We need to extend the existing backend rather than blindly introduce another backend or duplicate existing infrastructure.

First, inspect:

- Current backend framework and architecture.
- Existing authentication.
- Existing database.
- Existing Scene Studio APIs.
- Existing file-upload implementation.
- Existing storage configuration.
- Existing user and administrator handling.
- Existing content caching and synchronization.

Then design the new backend functionality around the existing architecture.

The backend must support:

1. Dynamic collections.
2. Categories and nested content.
3. Markdown document uploads.
4. Markdown document retrieval.
5. Document editing.
6. Document deletion.
7. Document movement.
8. Category management.
9. Ordering and reordering.
10. Bookmark-related data where synchronization is needed.
11. Administrator authorization.
12. Draft content changes.
13. Batch publishing.
14. Retrieving the latest published structure.

The design should be reusable for Hadith, Learn Islam, and future collections.

Do not hardcode category names, document titles, or content in the frontend.

Content should be loaded from the backend.

Maintain sensible local caching so users can access previously loaded content when appropriate.

Ensure that published content is consistent across devices and users.

Use appropriate database transactions for publishing and batch operations.

Consider document versioning and conflict detection so concurrent administrator edits do not silently overwrite one another.

Do not break the existing Scene Studio backend functionality.

# 10. Design Direction

Safina should retain its own identity.

Use the current design language as the starting point:

- Soft, warm, natural backgrounds in light mode.
- Muted green and olive accents.
- Rounded rectangular cards.
- Elegant typography.
- Subtle borders and shadows.
- Beautiful environmental card backgrounds.
- Clean spacing and alignment.
- Minimal, recognizable icons.

Improve the consistency and visual quality throughout the application.

Avoid:

- Excessively crowded screens.
- Unnecessary icons.
- Excessive decoration.
- Oversized controls.
- Too many nested menus.
- Inconsistent card designs.
- Unnecessary animations.
- Brown-tinted dark mode.

The app should feel like a peaceful place for reading and remembrance.

Prioritize usability and readability over decoration.

The four main navigation sections should feel like parts of one coherent application.

# 11. Implementation Strategy

Do not attempt to modify everything blindly in one pass.

Work systematically.

### Phase 1 — Existing project audit

Inspect the current frontend and backend.

Identify:

- Existing screen structure.
- Navigation implementation.
- Quran implementation.
- Current Dhikr implementation.
- Scene Studio functionality.
- Bookmark system.
- Reminder implementation.
- Widget implementation.
- Theme and warmth settings.
- Backend authentication.
- Database and storage.
- Existing API contracts.

Understand what can be reused.

Identify potential breaking changes and dependencies.

### Phase 2 — Navigation and UI restructuring

Implement the four-tab navigation:

Home, Read, Dhikr, Media.

Simplify the Home header.

Create the new Home layout.

Move existing Dhikr functionality into the Dhikr tab.

Build the Read library interface.

Reuse the current Quran screens.

### Phase 3 — Reading collections

Implement reusable category and Markdown document components.

Implement Hadith and Learn Islam using the same collection architecture.

Implement the English-only Markdown reader.

Add bookmarks, document search, text settings, copy, and auto-scroll.

### Phase 4 — Administrator mode and backend

Implement secure administrator identification.

Add Developer Mode.

Build the category and document management interfaces.

Implement Markdown upload and editing with preview.

Implement multi-selection and batch movement.

Implement draft changes and one-time publishing.

Verify that published changes appear for normal users.

### Phase 5 — Settings, reminders, and widgets

Consolidate global settings.

Improve light and dark themes.

Add Hadith reminders.

Add the Hadith widget.

Verify that existing Quran settings and functionality still work.

### Phase 6 — Media

Investigate YouTube technical and policy limitations.

Implement the most reliable supported subscription-only experience.

Test navigation restrictions, video playback, Shorts behaviour, and authentication.

### Phase 7 — Testing and refinement

Test the full application as both:

- A normal user.
- An administrator with Developer Mode enabled.

Check all screens and workflows.

Test empty states, network failures, upload failures, publishing failures, and simultaneous changes.

Check that existing Quran and Dhikr functionality has not regressed.

Check different device sizes and ensure the UI is responsive.

# 12. Important Development Rules

These requirements are mandatory:

1. Inspect the existing code before making architectural decisions.
2. Preserve existing working functionality unless a change is explicitly requested.
3. Reuse existing components and services where appropriate.
4. Avoid duplicating the Quran reader or building separate implementations for Hadith and Learn Islam when reusable components are possible.
5. Never rely on client-side checks alone for administrator security.
6. Never hardcode dynamically managed categories or documents.
7. Make publishing atomic and protect pending administrator changes from accidental loss.
8. Ensure normal users see only published content.
9. Make sure the app remains usable when the backend is temporarily unavailable, wherever existing offline architecture permits.
10. Do not replace working features with mock screens or placeholder functionality.
11. Do not claim that a feature is complete if it is only visually implemented.
12. Do not silently work around YouTube restrictions or claim restrictions are enforced when they are not.
13. Keep the code modular, maintainable, and consistent with the existing project.
14. Update database migrations, API contracts, and tests when backend functionality changes.
15. Do not make unrelated changes to existing features.

# 13. Expected Final Result

The final application should have the following structure:

**HOME**
- Safina heading.
- One heart-shaped global Settings icon.
- Quran card.
- Hadith card.
- Learn Islam card.
- One Recently Used Dhikr card.
- Persistent bottom navigation.

**READ**
- Quran.
- Hadith.
    - Categories.
    - Markdown documents.
    - Hadith bookmarks.
    - Search.
    - English reading interface.
- Learn Islam.
    - Categories.
    - Markdown documents.
    - Bookmarks.
    - Search.
    - English reading interface.
- Administrator-managed additional collections where supported.

**DHIKR**
- Search.
- Existing Studio functionality.
- Existing upload functionality.
- Multiple Dhikr cards.
- Existing Dhikr reading and usage features.

**MEDIA**
- Restricted YouTube subscription experience.
- Subscribed channels' available content.
- Video playback without recommendations.
- No unrestricted Home, Search, Explore, or Shorts browsing.

**GLOBAL SETTINGS**
- Existing application settings.
- Developer Mode for authorized administrators.
- Theme and warmth.
- Quran reminders.
- Hadith reminders.
- Other existing settings.

The most important goal is to make Safina a beautiful, scalable, and convenient place for reading the Quran, Hadith, Islamic material, and Dhikr, while keeping the media experience intentionally distraction-free.

**Start by auditing the existing project and presenting the current architecture, the proposed changes, and any technical limitations. Then implement the work in phases, testing each phase before moving to the next.**